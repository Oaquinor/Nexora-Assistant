"""Operator-confirmed, single-account agent catalog and bounded automatic routing."""
import re
import unicodedata
MODEL_PATTERN = re.compile(r"openclaw(?:/[A-Za-z0-9_.-]{1,64})?\Z")

class Catalog:
    def __init__(self, default, entries=None):
        if entries is None:
            entries=[{"id":default,"label":"Agente predeterminado","tier":"standard"}]
        if not isinstance(entries,list) or not 1<=len(entries)<=12:
            raise ValueError("Configure 1–12 explicitly approved agents")
        self.entries={}
        for e in entries:
            if not isinstance(e,dict) or set(e)!={"id","label","tier"}:
                raise ValueError("Invalid catalog entry")
            key,label,tier=e["id"],e["label"],e["tier"]
            if not isinstance(key,str) or not MODEL_PATTERN.fullmatch(key) or key in self.entries:
                raise ValueError("Invalid or duplicate agent")
            if not isinstance(label,str) or not 1<=len(label.strip())<=80 or any(ord(c)<32 for c in label):
                raise ValueError("Invalid display label")
            if tier not in ("fast","standard","advanced"):
                raise ValueError("Invalid model tier")
            self.entries[key]={"id":key,"label":label.strip(),"tier":tier}
        if default not in self.entries:
            raise ValueError("Default must be approved")
        self.default=default
    def public(self):
        return {"default":self.default,"automatic":True,"models":list(self.entries.values())}
    def route(self, requested, messages):
        if requested!="auto":
            if not isinstance(requested,str) or requested not in self.entries:
                raise ValueError("Agent is not approved")
            return self.entries[requested]
        # Choose only from the operator-approved catalog. Never invoke a second model
        # for routing, retry paid alternatives, or grant additional tools.
        last=messages[-1]["content"]
        norm="".join(c for c in unicodedata.normalize("NFKD",last.lower()) if not unicodedata.combining(c))
        complex_task=len(last)>1200 or any(re.search(r"\b"+term+r"\b",norm) for term in ("analiza","auditoria","arquitectura","programa","depura","investiga","compara","estrategia","detalladamente"))
        tier="advanced" if complex_task else "fast"
        return next((e for e in self.entries.values() if e["tier"]==tier),self.entries[self.default])
