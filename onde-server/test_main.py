import os
import tempfile
import unittest
from unittest.mock import patch
from fastapi.testclient import TestClient
import main

class AccountTest(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        for obj,key,value in [(main,"DATABASE_URL",""),(main,"DB",self.temp.name+"/test.sqlite3"),(main,"ORIGIN","https://example.org"),(main,"PLANS",{"Monthly":"P-M","Annual":"P-A"})]:
            p = patch.object(obj,key,value)
            p.start()
            self.addCleanup(p.stop)
        p = patch.dict(os.environ, {"PAYPAL_CLIENT_ID":"fake","PAYPAL_CLIENT_SECRET":"fake","ONDE_LICENSED_IDS":""})
        p.start()
        self.addCleanup(p.stop)
        self.client=TestClient(main.app)
        self.creds={"alias":"test","password":"one-example-only"}
        self.assertEqual(self.client.post("/status").status_code,401)
        self.token=self.client.post("/register",json=self.creds).json()["token"]
        self.client.headers["Authorization"]="Bearer "+self.token
        with main.db() as c:
            self.account=c.execute("SELECT id FROM accounts WHERE alias=?",("test",)).fetchone()["id"]

    def test_persistent_session_and_logout(self):
        with patch.object(main.time,"time",return_value=main.time.time()+2*86400):
            self.assertEqual(self.client.post("/status").json(),{"plan":"Free","offline":[]})
            self.assertEqual(self.client.post("/logout").status_code,200)
            self.assertEqual(self.client.post("/status").status_code,401)
        self.assertEqual(self.client.post("/register",json=self.creds).status_code,409)
        self.assertEqual(self.client.post("/login",json=dict(self.creds,password="wrong-password-example")).status_code,401)
        fresh=self.client.post("/login",json=self.creds).json()["token"]
        self.assertNotEqual(self.token,fresh)
        self.client.headers["Authorization"]="Bearer "+fresh
        with patch.object(main.time,"time",return_value=main.time.time()+31*86400):
            self.assertEqual(self.client.post("/status").status_code,401)

    def plan(self, name):
        return {"id": main.PLANS[name],"status":"ACTIVE","billing_cycles":[{"tenure_type":"REGULAR","total_cycles":0,
            "frequency":{"interval_unit":"MONTH" if name=="Monthly" else "YEAR","interval_count":1},
            "pricing_scheme":{"fixed_price":{"currency_code":"EUR","value":"4.99" if name=="Monthly" else "49.99"}}}]}

    def test_checkout_and_verified_entitlement(self):
        states={}
        def fake(method,path,body=None,request_id=None):
            if "/plans/" in path:
                return self.plan("Monthly" if path.endswith("P-M") else "Annual")
            if method=="POST":
                name="Monthly" if body["plan_id"]=="P-M" else "Annual"
                sid="I-M" if name=="Monthly" else "I-A"
                self.assertEqual(body["custom_id"],self.account)
                self.assertTrue(request_id)
                states[sid]={"id":sid,"plan_id":body["plan_id"],"custom_id":self.account,"status":"APPROVAL_PENDING",
                     "links":[{"rel":"approve","href":"https://www.sandbox.paypal.com/test"}]}
                return states[sid]
            return states[path.split("/")[-1]]
        with patch.object(main,"paypal",side_effect=fake):
            self.assertEqual(self.client.post("/checkout",json={"plan":"Free"}).status_code,422)
            self.assertEqual(self.client.post("/checkout",json={"plan":"Monthly","price":0}).status_code,200)
            self.assertEqual(self.client.post("/checkout",json={"plan":"Monthly"}).status_code,200)
            self.assertEqual(self.client.post("/checkout",json={"plan":"Annual"}).status_code,409)
            self.assertEqual(self.client.post("/status").json()["plan"],"Free")
            states["I-M"]["status"]="ACTIVE"
            self.assertEqual(self.client.post("/status").json()["plan"],"Free")
            states["I-M"]["billing_info"]={"last_payment":{"amount":{"currency_code":"EUR","value":"4.99"}}}
            self.assertEqual(self.client.post("/status").json()["plan"],"Monthly")
            states["I-M"]["custom_id"]="other"
            self.assertEqual(self.client.post("/status").status_code,502)
            states["I-M"]["custom_id"]=self.account
            self.assertEqual(self.client.post("/portal").status_code,200)
            states["I-M"]["status"]="CANCELLED"
            self.assertEqual(self.client.post("/status").json()["plan"],"Free")
            self.assertEqual(self.client.post("/checkout",json={"plan":"Annual"}).status_code,200)
            states["I-A"]["status"]="ACTIVE"
            states["I-A"]["billing_info"]={"last_payment":{"amount":{"currency_code":"EUR","value":"49.99"}}}
            self.assertEqual(self.client.post("/status").json()["plan"],"Annual")
            states["I-A"]["status"]="SUSPENDED"
            self.assertEqual(self.client.post("/status").json()["plan"],"Free")

    def test_sandbox_provisioning_is_repeatable(self):
        requests=[]
        def fake(method,path,body=None,request_id=None):
            if method=="POST":
                requests.append((path,body,request_id))
                if "/catalogs/" in path:
                    return {"id":"PROD-ONDE"}
                name="Monthly" if body["billing_cycles"][0]["frequency"]["interval_unit"]=="MONTH" else "Annual"
                return {"id":"P-M" if name=="Monthly" else "P-A"}
            return self.plan("Monthly" if path.endswith("P-M") else "Annual")
        with patch.object(main,"paypal",side_effect=fake), patch("builtins.print"):
            main.provision_paypal()
            main.provision_paypal()
        self.assertEqual(len(requests),3)
        self.assertTrue(all(k for _,_,k in requests))
        self.assertEqual(requests[1][1]["billing_cycles"][0]["pricing_scheme"]["fixed_price"]["value"],"4.99")
        self.assertEqual(requests[2][1]["billing_cycles"][0]["pricing_scheme"]["fixed_price"]["value"],"49.99")

    def test_reject_bad_price_and_host(self):
        wrong=self.plan("Monthly")
        wrong["billing_cycles"][0]["pricing_scheme"]["fixed_price"]["value"]="0"
        with patch.object(main,"paypal",return_value=wrong):
            self.assertEqual(self.client.post("/checkout",json={"plan":"Monthly"}).status_code,503)
        self.assertEqual(self.client.post("/status").json()["plan"],"Free")
        with self.assertRaises(main.HTTPException):
            main.approval({"links":[{"rel":"approve","href":"https://www.sandbox.paypal.com.evil.example"}]})

if __name__=="__main__":
    unittest.main()
