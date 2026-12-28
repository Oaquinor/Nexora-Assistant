package com.ojunny.nexora.qa;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import java.nio.charset.StandardCharsets;

/** Counts a local synthetic Android dispatch; discards message text without sending it anywhere. */
public final class ReplyReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context c,Intent i){
        int count=0;
        try(java.io.FileInputStream in=c.openFileInput("replies.txt")){byte[] b=new byte[32];int size=in.read(b);if(size>0)count=Integer.parseInt(new String(b,0,size,StandardCharsets.UTF_8));}
        catch(Exception ignored){}
        try(java.io.FileOutputStream out=c.openFileOutput("replies.txt",Context.MODE_PRIVATE)){out.write(Integer.toString(count+1).getBytes(StandardCharsets.UTF_8));}
        catch(java.io.IOException e){throw new IllegalStateException(e);}
    }
}
