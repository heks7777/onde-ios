"""Private API for Onde. Terminate TLS at a trusted, rate-limiting proxy."""
import hashlib
import hmac
import os
import secrets
import sqlite3
import time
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
PRICES = {"Monthly": os.getenv("ONDE_MONTHLY_PRICE"), "Annual": os.getenv("ONDE_ANNUAL_PRICE")}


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
    c.execute("INSERT INTO sessions VALUES (?,?,?)", (hashlib.sha256(token.encode()).digest(), account, now + 86400))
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


def stripe(method,path,fields,key=None):
    secret = os.getenv("STRIPE_SECRET_KEY","")
    if not secret or (not secret.startswith("sk_test_") and os.getenv("ONDE_ENABLE_LIVE") != "yes"):
        raise HTTPException(503)
    headers = {"Authorization": "Bearer "+secret}
    if key:
        headers["Idempotency-Key"] = key
    try:
        res = httpx.request(method,"https://api.stripe.com/v1/"+path, headers=headers,
                            timeout=12, **({"params":fields} if method=="GET" else {"data":fields}))
        res.raise_for_status()
        return res.json()
    except (httpx.HTTPError,ValueError):
        raise HTTPException(502) from None


def subscriptions(customer):
    if not customer:
        return []
    return stripe("GET","subscriptions",{"customer":customer,"status":"all","limit":100})["data"]


def matching(sub):
    for item in sub["items"]["data"]:
        for name,price in PRICES.items():
            if price and item["price"]["id"] == price:
                return name
    return None


@app.post("/status")
def status(account=Depends(user)):
    for sub in subscriptions(account["customer"]):
        plan = matching(sub)
        if plan and sub["status"] in ("active","trialing"):
            return {"plan":plan,"offline":[s.strip() for s in os.getenv("ONDE_LICENSED_IDS","").split(",") if s.strip()]}
    return {"plan":"Free","offline":[]}


def configured():
    if urlparse(ORIGIN).scheme!="https" or not urlparse(ORIGIN).hostname or not all(PRICES.values()) or len(set(PRICES.values())) != 2:
        raise HTTPException(503)


@app.post("/checkout")
def checkout(selection: Selection, account=Depends(user)):
    configured()
    price = PRICES[selection.plan]
    details = stripe("GET","prices/"+price,{})
    interval, cents = ("month",499) if selection.plan == "Monthly" else ("year",4999)
    recurring = details.get("recurring") or {}
    if (not details.get("active") or details.get("currency")!="eur" or details.get("unit_amount")!=cents
        or recurring.get("interval")!=interval or recurring.get("interval_count")!=1
        or recurring.get("usage_type")!="licensed"):
        raise HTTPException(503)
    account_id = account["id"]
    customer = account["customer"]
    if not customer:
        customer = stripe("POST","customers",{"metadata[account]":account_id},"customer-"+account_id)["id"]
        with db() as c:
            c.execute("UPDATE accounts SET customer=? WHERE id=? AND customer IS NULL",(customer,account_id))
            customer = c.execute("SELECT customer FROM accounts WHERE id=?",(account_id,)).fetchone()["customer"]
    if any(matching(s) and s["status"] not in ("canceled","incomplete_expired") for s in subscriptions(customer)):
        raise HTTPException(409)
    # Reuse a pending checkout rather than creating duplicate subscriptions.
    pending = stripe("GET","checkout/sessions",{"customer":customer,"status":"open","limit":10})["data"]
    for entry in pending:
        if entry["mode"] == "subscription":
            if entry.get("metadata",{}).get("plan")==selection.plan:
                return {"url":entry["url"]}
            stripe("POST","checkout/sessions/"+entry["id"]+"/expire",{})
    data = {"customer":customer, "mode":"subscription","line_items[0][price]":PRICES[selection.plan],
            "line_items[0][quantity]":"1", "metadata[plan]":selection.plan,
            "success_url":ORIGIN+"/return", "cancel_url":ORIGIN+"/return"}
    result = stripe("POST","checkout/sessions",data,"checkout-"+account_id+"-"+str(int(time.time())//10))
    return {"url":result["url"]}


@app.post("/portal")
def portal(account=Depends(user)):
    configured()
    if not account["customer"]:
        raise HTTPException(404)
    result = stripe("POST","billing_portal/sessions",{"customer":account["customer"],"return_url":ORIGIN+"/return"})
    return {"url":result["url"]}


@app.get("/return",response_class=PlainTextResponse)
def finish():
    return "Retourne dans Onde et appuie sur « Vérifier mon abonnement »."
