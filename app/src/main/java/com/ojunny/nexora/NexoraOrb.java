package com.ojunny.nexora;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.*;
import android.view.View;

/** Quiet native presence mark; no simulated listening or activity state. */
final class NexoraOrb extends View {
    private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);private float phase;private ValueAnimator anim;
    NexoraOrb(Context ctx){super(ctx);setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);}
    private void start(){
        if(anim!=null||!isAttachedToWindow()||getWindowVisibility()!=VISIBLE||!ValueAnimator.areAnimatorsEnabled())return;
        anim=ValueAnimator.ofFloat(0f,1f);anim.setDuration(12000);anim.setRepeatCount(ValueAnimator.INFINITE);anim.setInterpolator(new android.view.animation.LinearInterpolator());
        anim.addUpdateListener(a->{phase=(float)a.getAnimatedValue();invalidate();});anim.start();
    }
    private void stop(){if(anim!=null){anim.cancel();anim=null;}}
    @Override protected void onAttachedToWindow(){super.onAttachedToWindow();start();}
    @Override protected void onDetachedFromWindow(){stop();super.onDetachedFromWindow();}
    @Override protected void onWindowVisibilityChanged(int visibility){super.onWindowVisibilityChanged(visibility);if(visibility==VISIBLE)start();else stop();}
    @Override protected void onDraw(Canvas c){
        super.onDraw(c);float x=getWidth()/2f,y=getHeight()/2f,r=Math.min(getWidth(),getHeight())*.35f;
        if(r<=0)return;
        c.save();c.translate(x,y);c.scale(r/38f,r/38f);
        p.setStyle(Paint.Style.FILL);p.setShader(new RadialGradient(0,0,60,new int[]{0x506b9de0,0x2455d9b3,0x000d171c},new float[]{0,.48f,1},Shader.TileMode.CLAMP));c.drawCircle(0,0,60,p);
        p.setShader(new RadialGradient(-12,-15,71,new int[]{0xff426b78,0xff243c47,0xff14282e},new float[]{0,.46f,1},Shader.TileMode.CLAMP));c.drawCircle(0,0,39,p);
        p.setShader(null);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(1);p.setColor(0xff547178);c.drawCircle(0,0,39,p);
        p.setStrokeWidth(1.3f);p.setColor(0x50a9bdfb);c.drawCircle(0,0,45,p);
        c.save();c.rotate(phase*360);p.setShader(new SweepGradient(0,0,new int[]{0x0088e5cc,0x0088e5cc,0xff88e5cc,0x00adbef7},new float[]{0,.35f,.54f,1}));
        p.setStrokeWidth(2.3f);p.setStrokeCap(Paint.Cap.ROUND);c.drawArc(-45,-45,45,45,0,360,false,p);c.restore();p.setShader(null);
        Path monogram=new Path();monogram.moveTo(-18,18);monogram.lineTo(-18,-7);monogram.cubicTo(-18,-19,-8,-20,-1,-9);monogram.lineTo(10,10);monogram.cubicTo(18,22,22,15,22,4);monogram.lineTo(22,-18);
        p.setStrokeWidth(7);p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeJoin(Paint.Join.ROUND);
        p.setShader(new LinearGradient(-22,18,24,-18,new int[]{DesignPolicy.TEAL,0xffb4d8f0,DesignPolicy.ACCENT},null,Shader.TileMode.CLAMP));c.drawPath(monogram,p);p.setShader(null);
        p.setStyle(Paint.Style.FILL);p.setColor(0xffe8fff6);c.drawCircle(22,-25,2.3f,p);c.restore();
    }
}
