package com.ojunny.nexora;
import java.util.Base64;
import java.nio.charset.StandardCharsets;
import org.junit.Test;
import static org.junit.Assert.*;

public class ManagedInviteTest{
    private String make(String url){return "NX1."+Base64.getUrlEncoder().withoutPadding().encodeToString(url.getBytes(StandardCharsets.UTF_8))+"."+"a".repeat(43);}
    @Test public void valid(){ManagedInvite i=ManagedInvite.parse(make("https://assistant.example"));assertEquals("https://assistant.example",i.origin);assertEquals("a".repeat(43),i.code);}
    @Test public void invalid(){for(String s:new String[]{make("http://assistant.example"),make("https://wrong.example/path"),make("https://name:pass@host.example"),"NX1.invalid.short"}){try{ManagedInvite.parse(s);fail(s);}catch(IllegalArgumentException expected){}}}
}
