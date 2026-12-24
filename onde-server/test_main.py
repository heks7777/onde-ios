import os
import tempfile
import unittest
from unittest.mock import patch
from fastapi.testclient import TestClient
import main

class AccountTest(unittest.TestCase):
    def test_plans(self):
        with patch.object(main,"DATABASE_URL",""), tempfile.TemporaryDirectory() as d, patch.object(main, "DB", d+"/test.sqlite3"), patch.dict(os.environ, {"ONDE_LICENSED_IDS":"demo"}), patch.object(main,"ORIGIN","https://example.org"), patch.object(main,"PRICES",{"Annual":"annual","Monthly":"monthly"}), patch.object(main,"stripe") as mock:
            client = TestClient(main.app)
            creds = {"alias":"test","password":"one-example-only"}
            self.assertEqual(client.post("/status").status_code,401)
            token = client.post("/register",json=creds).json()["token"]
            self.assertEqual(client.post("/register",json=creds).status_code,409)
            self.assertEqual(client.post("/login",json=dict(creds,password="incorrect-example")).status_code,401)
            self.assertNotEqual(token,client.post("/login",json=creds).json()["token"])
            client.headers["Authorization"]="Bearer "+token
            self.assertEqual(client.post("/status").json(),{"plan":"Free","offline":[]})
            self.assertEqual(client.post("/checkout",json={"plan":"Free"}).status_code,422)
            price_info={"active":True,"currency":"eur","unit_amount":499,"recurring":{"interval":"month","interval_count":1,"usage_type":"licensed"}}
            mock.return_value=price_info
            self.assertEqual(client.post("/checkout",json={"plan":"Annual"}).status_code,503)
            mock.side_effect=[price_info,{"id":"cus_test"},{"data":[]},{"data":[]},{"url":"https://checkout.stripe.com/test"}]
            self.assertEqual(client.post("/checkout",json={"plan":"Monthly","price":0}).status_code,200)
            self.assertEqual(mock.call_args.args[2]["line_items[0][price]"],"monthly")
            mock.side_effect=None
            for state,price,expected in [("active","annual","Annual"),("trialing","monthly","Monthly"),("canceled","annual","Free"),("past_due","monthly","Free"),("active","unknown","Free")]:
                mock.return_value={"data":[{"status":state,"items":{"data":[{"price":{"id":price}}]}}]}
                body=client.post("/status").json()
                self.assertEqual(body["plan"],expected)
                self.assertEqual(body["offline"],[] if expected=="Free" else ["demo"])
                if expected!="Free":
                    mock.side_effect=[price_info,mock.return_value]
                    self.assertEqual(client.post("/checkout",json={"plan":"Monthly"}).status_code,409)
                    mock.side_effect=None
            mock.return_value={"url":"https://billing.stripe.com/example"}
            self.assertEqual(client.post("/portal").status_code,200)
            client.headers["Authorization"]="Bearer invalid"
            self.assertEqual(client.post("/status").status_code,401)

if __name__=="__main__":
    unittest.main()
