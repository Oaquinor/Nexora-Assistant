package com.ojunny.nexora;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.*;
import android.view.View;

/** Lightweight native hero illustration with reduced-motion support. */
final class NexoraOrb extends View {
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);private float phase;private ValueAnimator anim;
    NexoraOrb(Context ctx){super(ctx);setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);}
    @Override protected void onAttachedToWindow(){super.onAttachedToWindow();if(ValueAnimator.areAnimatorsEnabled()){anim=ValueAnimator.ofFloat(0f,1f);anim.setDuration(8000);anim.setRepeatCount(ValueAnimator.INFINITE);anim.addUpdateListener(a->{phase=(float)a.getAnimatedValue();invalidate();});anim.start();}}
    @Override protected void onDetachedFromWindow(){if(anim!=null){anim.cancel();anim=null;}super.onDetachedFromWindow();}
    @Override protected void onDraw(Canvas c){
        super.onDraw(c);float x=getWidth()/2f,y=getHeight()/2f,r=Math.min(getWidth(),getHeight())*.32f;
        if(r<=0)return;
        paint.setShader(new RadialGradient(x,y,r*1.6f,new int[]{0x885c75fa,0x336feacb,0x000d1428},null,Shader.TileMode.CLAMP));c.drawCircle(x,y,r*1.6f,paint);
        paint.setShader(new LinearGradient(x-r,y-r,x+r,y+r,new int[]{0xffb6a6ff,0xff5eead4,0xff6076e8},null,Shader.TileMode.CLAMP));c.drawCircle(x,y,r,paint);
        paint.setShader(new RadialGradient(x-r*.3f,y-r*.32f,r*1.5f,new int[]{0xfff4f7ff,0xff8fa4fa,0xff2b3e8e},null,Shader.TileMode.CLAMP));c.drawCircle(x,y,r*.77f,paint);paint.setShader(null);
        paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(Math.max(2,r*.028f));
        for(int i=0;i<3;i++){c.save();c.rotate(phase*360+i*60,x,y);paint.setColor(0xaac7d8ff);c.drawOval(x-r*1.37f,y-r*.43f,x+r*1.37f,y+r*.43f,paint);c.restore();}
        paint.setStyle(Paint.Style.FILL);paint.setColor(0xfff5fbff);float sx=x+(float)Math.cos(phase*2*Math.PI)*r*1.25f,sy=y+(float)Math.sin(phase*2*Math.PI)*r*.7f;c.drawCircle(sx,sy,r*.065f,paint);
    }
}
