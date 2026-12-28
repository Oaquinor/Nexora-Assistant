import json
import threading
import unittest
from urllib.parse import urlencode
from urllib.request import Request, urlopen
from urllib.error import HTTPError
from xml.etree.ElementTree import fromstring
from reception import Reception, create_server
from twilio.request_validator import RequestValidator

class VoiceTest(unittest.TestCase):
    def setUp(self):
        self.now=1000
        self.token="fictional-provider-token-for-test"
        self.operator="operator-only-fake-key-abcdefghijk"
        self.account="AC"+"1"*32
        self.number="+15550102030"
        self.origin="https://pilot.invalid"
        self.params={"AccountSid":self.account,"To":self.number,"CallSid":"CA"+"2"*32}
        self.rec=Reception("Oliver",self.origin,self.account,self.number,lambda:self.now)
        self.s=create_server(self.rec,self.token,self.operator)
        self.base="http://127.0.0.1:"+str(self.s.server_address[1])
        self.t=threading.Thread(target=self.s.serve_forever,daemon=True)
        self.t.start()
    def tearDown(self):
        self.s.shutdown()
        self.s.server_close()
        self.t.join()
    def request(self,path,data=None,headers=None):
        r=Request(self.base+path,data=data,headers=headers or {})
        try:
            with urlopen(r,timeout=2) as res: return res.status,res.read()
        except HTTPError as e: return e.code,e.read()
    def provider(self,path,extra=None,signature=None):
        p=self.params| (extra or {})
        sig=RequestValidator(self.token).compute_signature(self.origin+path,p) if signature is None else signature
        return self.request(path,urlencode(p).encode(),{"Content-Type":"application/x-www-form-urlencoded","X-Twilio-Signature":sig})
    def operator_req(self,path,data=None,authorized=True):
        return self.request(path,None if data is None else json.dumps(data).encode(),{"Authorization":"Bearer "+self.operator} if authorized else {})
    def arm(self):
        self.assertEqual(200,self.operator_req("/operator/arm",{"minutes":30})[0])
    def test_voice_flow(self):
        self.arm()
        code,xml=self.provider("/voice/incoming")
        self.assertEqual(200,code)
        root=fromstring(xml)
        self.assertIn("asistente virtual de Oliver",root.find("Say").text)
        self.assertEqual("dtmf",root.find("Gather").attrib["input"])
        self.assertEqual(self.origin+"/voice/consent",root.find("Gather").attrib["action"])
        self.assertEqual([],json.loads(self.operator_req("/operator/notes")[1])["notes"])
        code,xml=self.provider("/voice/consent",{"Digits":"1"})
        self.assertEqual("speech",fromstring(xml).find("Gather").attrib["input"])
        code,xml=self.provider("/voice/note",{"SpeechResult":"Juan llama por la reunión de mañana"})
        self.assertEqual(200,code)
        self.assertIn("quedó anotado",fromstring(xml).find("Say").text)
        notes=json.loads(self.operator_req("/operator/notes")[1])["notes"]
        self.assertEqual(1,len(notes))
        self.assertEqual("Juan llama por la reunión de mañana",notes[0]["text"])
        self.assertNotIn(self.number,json.dumps(notes))
        self.provider("/voice/note",{"SpeechResult":"repetición no autorizada"})
        self.assertEqual(notes,json.loads(self.operator_req("/operator/notes")[1])["notes"])
    def test_no_permission_or_wrong_number(self):
        self.assertEqual(403,self.provider("/voice/incoming",signature="forged")[0])
        self.assertEqual(401,self.operator_req("/operator/arm",{"minutes":30},False)[0])
        self.assertEqual(401,self.operator_req("/operator/notes",authorized=False)[0])
        self.arm()
        self.assertEqual(403,self.provider("/voice/incoming",{"To":"+15550999999"})[0])
        self.assertEqual(403,self.provider("/voice/incoming",{"AccountSid":"AC"+"f"*32})[0])
    def test_decline_no_transcription(self):
        self.arm()
        self.provider("/voice/incoming")
        _,xml=self.provider("/voice/consent",{"Digits":"2"})
        self.assertIsNone(fromstring(xml).find("Gather"))
        self.provider("/voice/note",{"SpeechResult":"No almacenar"})
        self.assertEqual([],json.loads(self.operator_req("/operator/notes")[1])["notes"])
    def test_no_active_and_expiry(self):
        _,xml=self.provider("/voice/incoming")
        self.assertIsNone(fromstring(xml).find("Gather"))
        self.arm()
        self.provider("/voice/incoming")
        self.now+=1801
        _,xml=self.provider("/voice/consent",{"Digits":"1"})
        self.assertIsNone(fromstring(xml).find("Gather"))
        self.assertEqual(0,json.loads(self.operator_req("/operator/notes")[1])["active_until"])
    def test_stop_disables_in_progress_and_replay(self):
        self.arm()
        self.provider("/voice/incoming")
        self.provider("/voice/consent",{"Digits":"1"})
        self.operator_req("/operator/stop",{})
        self.provider("/voice/note",{"SpeechResult":"No almacenar"})
        self.arm()
        _,xml=self.provider("/voice/incoming")
        self.assertIsNone(fromstring(xml).find("Gather"))
        self.assertEqual([],json.loads(self.operator_req("/operator/notes")[1])["notes"])
    def test_clear_and_retention(self):
        self.arm()
        self.provider("/voice/incoming")
        self.provider("/voice/consent",{"Digits":"1"})
        self.provider("/voice/note",{"SpeechResult":"Mensaje ficticio"})
        self.operator_req("/operator/clear",{})
        self.assertEqual([],json.loads(self.operator_req("/operator/notes")[1])["notes"])
        self.params["CallSid"]="CA"+"3"*32
        self.provider("/voice/incoming")
        self.provider("/voice/consent",{"Digits":"1"})
        self.provider("/voice/note",{"SpeechResult":"Caducará"})
        self.now+=24*3600
        self.assertEqual([],json.loads(self.operator_req("/operator/notes")[1])["notes"])
    def test_reject_bad_duration(self):
        for val in (0,999999,"30",True):
            self.assertEqual(400,self.operator_req("/operator/arm",{"minutes":val})[0])
    def test_no_consent_out_of_order(self):
        self.arm()
        self.provider("/voice/incoming")
        self.provider("/voice/note",{"SpeechResult":"No autorizado"})
        self.assertEqual([],json.loads(self.operator_req("/operator/notes")[1])["notes"])

if __name__=="__main__":
    unittest.main()
