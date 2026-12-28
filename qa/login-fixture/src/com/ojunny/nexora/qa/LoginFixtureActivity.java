package com.ojunny.nexora.qa;
import android.app.Activity;
import android.os.Bundle;
import android.net.Uri;
import android.widget.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;

/** CI-only browser fixture: does not connect to the internet, only returns synthetic OAuth denial. */
public final class LoginFixtureActivity extends Activity {
    @Override public void onCreate(Bundle state){
        super.onCreate(state);LinearLayout root=new LinearLayout(this);root.setOrientation(1);float dpi=getResources().getDisplayMetrics().density;root.setPadding((int)(24*dpi),(int)(96*dpi),(int)(24*dpi),(int)(24*dpi));
        TextView label=new TextView(this);label.setText("Nexora QA · sin cuenta real");label.setTextSize(20);label.setPadding(0,0,0,(int)(16*dpi));root.addView(label);
        Uri auth=getIntent().getData();boolean valid=false;Uri callback=null;
        try{
            if(auth!=null&&"https".equals(auth.getScheme())&&"auth.openai.com".equals(auth.getHost())&&"/api/accounts/authorize".equals(auth.getPath())){
                callback=Uri.parse(auth.getQueryParameter("redirect_uri"));valid="http".equals(callback.getScheme())&&"127.0.0.1".equals(callback.getHost())&&"/auth/callback".equals(callback.getPath())&&callback.getPort()>0
                    &&"dynamic_agent_client".equals(auth.getQueryParameter("client_id"))&&"Nexora Assistant".equals(auth.getQueryParameter("agent_name_hint"))&&"S256".equals(auth.getQueryParameter("code_challenge_method"))&&auth.getQueryParameter("code_challenge").length()==43&&auth.getQueryParameter("state").length()==43&&auth.getQueryParameter("nonce").length()==43;
            }
        }catch(Exception ignored){}
        Button denial=new Button(this);denial.setText("Denegar autorización QA");denial.setEnabled(valid);root.addView(denial);Button back=new Button(this);back.setText("Volver sin autorizar");root.addView(back);back.setOnClickListener(v->finish());
        final Uri target=callback;denial.setOnClickListener(v->new Thread(()->{
            boolean ok=false;try(Socket s=new Socket()){s.connect(new InetSocketAddress("127.0.0.1",target.getPort()),3000);s.setSoTimeout(3000);
                String path="/auth/callback?error=access_denied&state="+auth.getQueryParameter("state");
                s.getOutputStream().write(("GET "+path+" HTTP/1.1\r\nHost: 127.0.0.1:"+target.getPort()+"\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.US_ASCII));s.getOutputStream().flush();
                try(BufferedReader in=new BufferedReader(new InputStreamReader(s.getInputStream(),StandardCharsets.UTF_8))){String response=in.readLine();ok=response!=null&&response.contains("400");}
            }catch(Exception ignored){}
            try(FileOutputStream o=openFileOutput("denied.txt",MODE_PRIVATE)){o.write((ok?"1":"0").getBytes(StandardCharsets.US_ASCII));}catch(Exception ignored){}
            runOnUiThread(this::finish);
        }).start());setContentView(root);
    }
}
