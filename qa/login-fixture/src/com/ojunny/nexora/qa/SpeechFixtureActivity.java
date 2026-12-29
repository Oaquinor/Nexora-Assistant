package com.ojunny.nexora.qa;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.speech.RecognizerIntent;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.ArrayList;

/** Disposable CI result fixture only; no mic, account, or network speech recognition. */
public final class SpeechFixtureActivity extends Activity {
    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        LinearLayout root=new LinearLayout(this);root.setOrientation(1);root.setPadding(32,200,32,24);
        TextView title=new TextView(this);title.setText("Dictado sintético QA · sin micrófono");root.addView(title);
        add(root,"Resultado reunión QA","Mira, estoy en una reunión, contéstame un mensaje");
        add(root,"Resultado hora QA","ocho de la mañana");
        setContentView(root);
    }
    private void add(LinearLayout root,String label,String phrase){
        Button b=new Button(this);b.setText(label);root.addView(b);b.setOnClickListener(v->{Intent result=new Intent();ArrayList<String> words=new ArrayList<>();words.add(phrase);result.putStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS,words);setResult(RESULT_OK,result);finish();});
    }
}
