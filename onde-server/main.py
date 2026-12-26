"""Private API for Onde. Terminate TLS at a trusted, rate-limiting proxy."""
import hashlib
import hmac
import os
import secrets
import sqlite3
import time
import re
from decimal import Decimal, InvalidOperation
from contextlib import contextmanager
from urllib.parse import urlparse

import httpx
from fastapi.exceptions import RequestValidationError
from fastapi.responses import JSONResponse
from fastapi import Depends, FastAPI, Header, HTTPException, Request
from fastapi.responses import PlainTextResponse
from pydantic import BaseModel, Field
from typing import Literal

app = FastAPI(docs_url=None, redoc_url=None, openapi_url=None)
DB = os.getenv("ONDE_DB", "onde.sqlite3")
DATABASE_URL = os.getenv("DATABASE_URL","")
if os.getenv("RENDER") and not DATABASE_URL:
    raise RuntimeError("Configure persistent PostgreSQL before starting Onde.")
ORIGIN = (os.getenv("ONDE_ORIGIN") or os.getenv("RENDER_EXTERNAL_URL","")).rstrip("/")
PLANS = {"Monthly": os.getenv("PAYPAL_MONTHLY_PLAN"), "Annual": os.getenv("PAYPAL_ANNUAL_PLAN")}
PAYPAL = "https://api-m.sandbox.paypal.com"
SESSION_SECONDS = 30 * 86400


@app.exception_handler(RequestValidationError)
async def validation_error(request, exc):
    return JSONResponse(status_code=422,content={"detail":"Champs invalides"})


@app.middleware("http")
async def privacy(request: Request, call_next):
    length = request.headers.get("content-length","0")
    if not length.isascii() or not length.isdigit() or len(length)>8 or int(length)>8192:
        return JSONResponse(status_code=413,content={})
    response = await call_next(request)
    response.headers["Cache-Control"] = "no-store"
    return response


@app.get("/health")
def health():
    with db() as c:
        c.execute("SELECT 1")
    return {"ok":True}


class Postgres:
    def __init__(self, conn):
        self.conn = conn

    def execute(self, query, args=()):
        # Only placeholders in static SQL are translated. Values remain bound.
        return self.conn.execute(query.replace("?","%s").replace(" BLOB"," BYTEA"),args)


@contextmanager
def db():
    if DATABASE_URL:
        import psycopg
        from psycopg.rows import dict_row
        with psycopg.connect(DATABASE_URL,sslmode="require",connect_timeout=10,
                             row_factory=dict_row,prepare_threshold=None) as conn:
            c = Postgres(conn)
            schema(c)
            yield c
        return
    conn = sqlite3.connect(DB, timeout=10)
    conn.row_factory = sqlite3.Row
    try:
        with conn:
            schema(conn)
            yield conn
    finally:
        conn.close()


def schema(conn):
    conn.execute("CREATE TABLE IF NOT EXISTS accounts (id TEXT PRIMARY KEY, alias TEXT UNIQUE, salt BLOB, verifier BLOB, customer TEXT UNIQUE)")
    conn.execute("CREATE TABLE IF NOT EXISTS sessions (digest BLOB PRIMARY KEY, account TEXT, expires INTEGER)")
    conn.execute("CREATE TABLE IF NOT EXISTS paypal_pending (account TEXT PRIMARY KEY, attempt TEXT NOT NULL, plan TEXT NOT NULL, subscription TEXT UNIQUE)")
    conn.execute("CREATE TABLE IF NOT EXISTS paypal_provision (kind TEXT PRIMARY KEY, attempt TEXT NOT NULL, resource TEXT)")
    conn.execute("CREATE TABLE IF NOT EXISTS limits (bucket TEXT PRIMARY KEY, hits INTEGER, expires INTEGER)")


class Credentials(BaseModel):
    alias: str = Field(min_length=3, max_length=32)
    password: str = Field(min_length=10, max_length=128, repr=False)


class Selection(BaseModel):
    plan: Literal["Monthly", "Annual"]


def quota(bucket, max_hits):
    now = int(time.time())
    with db() as c:
        c.execute("DELETE FROM limits WHERE expires <= ?", (now,))
        c.execute("INSERT INTO limits VALUES (?,1,?) ON CONFLICT(bucket) DO UPDATE SET hits=limits.hits+1", (bucket, now + 60))
        hits = c.execute("SELECT hits FROM limits WHERE bucket=?", (bucket,)).fetchone()["hits"]
    if hits > max_hits:
        raise HTTPException(429)


def verifier(password, salt):
    return hashlib.scrypt(password.encode(), salt=salt, n=2**15, r=8, p=3, maxmem=64*1024*1024)


def session(c, account):
    token = secrets.token_urlsafe(32)
    now = int(time.time())
    c.execute("DELETE FROM sessions WHERE expires<=?", (now,))
    c.execute("INSERT INTO sessions VALUES (?,?,?)", (hashlib.sha256(token.encode()).digest(), account, now + SESSION_SECONDS))
    return {"token": token}


def identity(creds, request):
    name = creds.alias.casefold()
    if not all(x.isalnum() or x in "._-" for x in name) or not creds.password.strip():
        raise HTTPException(400)
    quota("ip-"+request.client.host, 15)
    quota("alias-"+name, 8)
    return name


@app.post("/register")
def register(creds: Credentials, request: Request):
    name = identity(creds,request)
    salt = secrets.token_bytes(16)
    account = secrets.token_hex(16)
    key = verifier(creds.password,salt)
    with db() as c:
        result = c.execute("INSERT INTO accounts VALUES (?,?,?,?,NULL) ON CONFLICT(alias) DO NOTHING",(account,name,salt,key))
        if not result.rowcount:
            raise HTTPException(409)
        return session(c, account)


@app.post("/login")
def login(creds: Credentials, request: Request):
    name = identity(creds,request)
    with db() as c:
        row = c.execute("SELECT * FROM accounts WHERE alias=?", (name,)).fetchone()
        candidate = verifier(creds.password,row["salt"] if row else bytes(16))
        if not row or not hmac.compare_digest(candidate,row["verifier"]):
            raise HTTPException(401)
        return session(c,row["id"])


def user(authorization: str = Header("")):
    if not authorization.startswith("Bearer "):
        raise HTTPException(401)
    digest = hashlib.sha256(authorization[7:].encode()).digest()
    with db() as c:
        row = c.execute("SELECT a.* FROM accounts a JOIN sessions s ON a.id=s.account WHERE s.digest=? AND s.expires>?", (digest,int(time.time()))).fetchone()
    if row is None:
        raise HTTPException(401)
    quota("account-"+row["id"], 30)
    return row


@app.post("/logout")
def logout(authorization: str = Header("")):
    if authorization.startswith("Bearer "):
        digest = hashlib.sha256(authorization[7:].encode()).digest()
        with db() as c:
            c.execute("DELETE FROM sessions WHERE digest=?", (digest,))
    return {"ok": True}


def paypal(method, path, body=None, request_id=None):
    client_id = os.getenv("PAYPAL_CLIENT_ID", "")
    secret = os.getenv("PAYPAL_CLIENT_SECRET", "")
    if not client_id or not secret:
        raise HTTPException(503)
    try:
        # Fixed sandbox host: production payments cannot be enabled by a flag.
        auth = httpx.post(PAYPAL+"/v1/oauth2/token", auth=(client_id,secret),
                          data={"grant_type":"client_credentials"}, timeout=12)
        auth.raise_for_status()
        headers = {"Authorization":"Bearer "+auth.json()["access_token"]}
        if request_id:
            headers["PayPal-Request-Id"] = request_id
        response = httpx.request(method,PAYPAL+path,headers=headers,json=body,timeout=12)
        response.raise_for_status()
        return response.json() if response.content else {}
    except (httpx.HTTPError,ValueError,KeyError):
        raise HTTPException(502) from None


def configured():
    if (urlparse(ORIGIN).scheme!="https" or not urlparse(ORIGIN).hostname or
        not all(PLANS.values()) or len(set(PLANS.values()))!=2 or
        not os.getenv("PAYPAL_CLIENT_ID") or not os.getenv("PAYPAL_CLIENT_SECRET")):
        raise HTTPException(503)


def same_price(value, cents):
    try:
        return value.get("currency_code")=="EUR" and Decimal(value.get("value",""))==Decimal(cents)/100
    except (InvalidOperation,TypeError):
        return False


def verify_plan(name):
    plan = paypal("GET","/v1/billing/plans/"+PLANS[name])
    cycles = plan.get("billing_cycles",[])
    frequency = "MONTH" if name=="Monthly" else "YEAR"
    cents = 499 if name=="Monthly" else 4999
    prefs = plan.get("payment_preferences",{})
    setup = prefs.get("setup_fee", {"currency_code":"EUR","value":"0"})
    taxes = plan.get("taxes",{})
    if (plan.get("id")!=PLANS[name] or plan.get("status")!="ACTIVE" or len(cycles)!=1 or
        cycles[0].get("tenure_type")!="REGULAR" or cycles[0].get("total_cycles")!=0 or
        cycles[0].get("frequency",{}).get("interval_unit")!=frequency or
        cycles[0].get("frequency",{}).get("interval_count")!=1 or
        not same_price(cycles[0].get("pricing_scheme",{}).get("fixed_price",{}),cents) or
        not same_price(setup,0) or str(taxes.get("percentage","0")) not in ("0","0.0","0.00")):
        raise HTTPException(503)


def subscription_info(record, account_id):
    if not record or not record["subscription"]:
        return None
    data = paypal("GET","/v1/billing/subscriptions/"+record["subscription"])
    if (data.get("id")!=record["subscription"] or data.get("custom_id")!=account_id or
        data.get("plan_id")!=PLANS.get(record["plan"])):
        raise HTTPException(502)
    return data


@app.post("/status")
def status(account=Depends(user)):
    with db() as c:
        record = c.execute("SELECT * FROM paypal_pending WHERE account=?", (account["id"],)).fetchone()
    sub = subscription_info(record,account["id"])
    if sub and sub.get("status")=="ACTIVE" and same_price(
        sub.get("billing_info",{}).get("last_payment",{}).get("amount",{}),
        499 if record["plan"]=="Monthly" else 4999):
        return {"plan":record["plan"],"offline":[s.strip() for s in os.getenv("ONDE_LICENSED_IDS","").split(",") if s.strip()]}
    return {"plan":"Free","offline":[]}


def approval(data):
    for link in data.get("links",[]):
        url = link.get("href","")
        target = urlparse(url)
        if (link.get("rel")=="approve" and target.scheme=="https" and
            target.netloc=="www.sandbox.paypal.com"):
            return url
    raise HTTPException(502)


@app.post("/checkout")
def checkout(selection: Selection, account=Depends(user)):
    configured()
    verify_plan(selection.plan)
    account_id = account["id"]
    # One checkout per account. Preserve the request ID across retries, even
    # if PayPal accepted the request but the HTTP response was lost.
    with db() as c:
        c.execute("INSERT INTO paypal_pending VALUES (?,?,?,NULL) ON CONFLICT(account) DO NOTHING",
                  (account_id,secrets.token_hex(16),selection.plan))
        record = c.execute("SELECT * FROM paypal_pending WHERE account=?", (account_id,)).fetchone()
        sub = subscription_info(record,account_id)
        if sub:
            if sub.get("status")=="APPROVAL_PENDING" and record["plan"]==selection.plan:
                return {"url":approval(sub)}
            if sub.get("status") not in ("CANCELLED","EXPIRED"):
                raise HTTPException(409)
            c.execute("UPDATE paypal_pending SET attempt=?,plan=?,subscription=NULL WHERE account=?",
                      (secrets.token_hex(16),selection.plan,account_id))
            record = c.execute("SELECT * FROM paypal_pending WHERE account=?", (account_id,)).fetchone()
        if record["plan"]!=selection.plan:
            raise HTTPException(409)
    data = paypal("POST","/v1/billing/subscriptions",
                  {"plan_id":PLANS[selection.plan],"custom_id":account_id,
                   "application_context":{"brand_name":"Onde — Test","user_action":"SUBSCRIBE_NOW",
                       "shipping_preference":"NO_SHIPPING","return_url":ORIGIN+"/return",
                       "cancel_url":ORIGIN+"/return"}},record["attempt"])
    sid = data.get("id","")
    if not re.fullmatch(r"I-[A-Z0-9]+",sid):
        raise HTTPException(502)
    url = approval(data)
    with db() as c:
        changed = c.execute("UPDATE paypal_pending SET subscription=? WHERE account=? AND attempt=?",
                            (sid,account_id,record["attempt"]))
        if not changed.rowcount:
            raise HTTPException(409)
    return {"url":url}


@app.post("/portal")
def portal(account=Depends(user)):
    configured()
    with db() as c:
        record = c.execute("SELECT * FROM paypal_pending WHERE account=?", (account["id"],)).fetchone()
    if not record or not record["subscription"]:
        raise HTTPException(404)
    return {"url":"https://www.sandbox.paypal.com/myaccount/autopay/connect/"}


@app.get("/return",response_class=PlainTextResponse)
def finish():
    return "Retourne dans Onde et appuie sur « Vérifier mon abonnement »."

def provision_resource(kind, path, body):
    # This command is explicitly run by the deployment owner; never exposed
    # as a public endpoint. Persist its request ID and result across restarts.
    with db() as c:
        c.execute("INSERT INTO paypal_provision VALUES (?,?,NULL) ON CONFLICT(kind) DO NOTHING",
                  (kind,secrets.token_hex(16)))
        row = c.execute("SELECT * FROM paypal_provision WHERE kind=?", (kind,)).fetchone()
        if row["resource"]:
            return row["resource"]
    result = paypal("POST",path,body,row["attempt"])
    resource = result.get("id","")
    prefix = "PROD-" if kind=="product" else "P-"
    if not resource.startswith(prefix):
        raise RuntimeError("Unexpected sandbox resource identifier")
    with db() as c:
        c.execute("UPDATE paypal_provision SET resource=? WHERE kind=? AND resource IS NULL",(resource,kind))
        return c.execute("SELECT resource FROM paypal_provision WHERE kind=?", (kind,)).fetchone()["resource"]


def provision_paypal():
    if not os.getenv("PAYPAL_CLIENT_ID") or not os.getenv("PAYPAL_CLIENT_SECRET"):
        raise RuntimeError("Configure the sandbox application credentials first.")
    product = provision_resource("product","/v1/catalogs/products",
        {"name":"Onde Club Sandbox","description":"Abonnements fictifs Onde, sans débit réel",
         "type":"SERVICE","category":"SOFTWARE"})
    for name,interval,cents in (("Monthly","MONTH","4.99"),("Annual","YEAR","49.99")):
        plan = provision_resource(name,"/v1/billing/plans",{
            "product_id":product,"name":"Onde Premium "+("mensuel" if name=="Monthly" else "annuel")+" (test)",
            "description":"Tarif fictif sans paiement réel","status":"ACTIVE",
            "billing_cycles":[{"frequency":{"interval_unit":interval,"interval_count":1},
                "tenure_type":"REGULAR","sequence":1,"total_cycles":0,
                "pricing_scheme":{"fixed_price":{"value":cents,"currency_code":"EUR"}}}],
            "payment_preferences":{"auto_bill_outstanding":True,
                "setup_fee":{"value":"0","currency_code":"EUR"},
                "setup_fee_failure_action":"CANCEL","payment_failure_threshold":1},
            "taxes":{"percentage":"0","inclusive":True}})
        PLANS[name]=plan
        verify_plan(name)
        print("PAYPAL_"+name.upper()+"_PLAN="+plan,flush=True)


if __name__=="__main__":
    import sys
    if sys.argv[1:] != ["--provision-paypal"]:
        raise SystemExit("Use uvicorn to run the API or --provision-paypal to prepare the sandbox.")
    provision_paypal()
