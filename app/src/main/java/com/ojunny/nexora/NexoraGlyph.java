package com.ojunny.nexora;

import android.graphics.*;
import android.graphics.drawable.Drawable;

/** Native consistent line icons, legible at 24dp without emoji/font dependencies. */
final class NexoraGlyph extends Drawable {
    private final String kind;private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);private final int color;
    NexoraGlyph(String kind,int color){this.kind=kind;this.color=color;p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(1.75f);p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeJoin(Paint.Join.ROUND);}
    @Override public void draw(Canvas c){
        Rect b=getBounds();float side=Math.min(b.width(),b.height());c.save();c.translate(b.exactCenterX()-side/2,b.exactCenterY()-side/2);c.scale(side/24f,side/24f);p.setColor(color);
        switch(kind){
            case "home"->{path(c,3,11,12,3.5f,21,11);path(c,5.5f,10,5.5f,20,10,20,10,15,14,15,14,20,18.5f,20,18.5f,10);}
            case "flows"->{c.drawCircle(5,6,2,p);c.drawCircle(19,18,2,p);c.drawCircle(19,6,2,p);path(c,7,6,17,6);path(c,5,8,5,14,9,18,17,18);}
            case "day"->{c.drawRoundRect(4,4,20,21,3,3,p);path(c,8,2.5f,8,6);path(c,16,2.5f,16,6);path(c,4,8,20,8);path(c,8,14,11,17,16,12);}
            case "connections"->{Path q=new Path();q.moveTo(10,9);q.lineTo(13,6);q.cubicTo(16,3,20,4,21,7);q.cubicTo(22,9,21,11,19,13);q.lineTo(17,15);c.drawPath(q,p);q.reset();q.moveTo(14,15);q.lineTo(11,18);q.cubicTo(8,21,4,20,3,17);q.cubicTo(2,15,3,13,5,11);q.lineTo(7,9);c.drawPath(q,p);path(c,9,15,15,9);}
            case "profile"->{c.drawCircle(12,8,3.4f,p);Path q=new Path();q.moveTo(4.5f,20);q.cubicTo(5.3f,13.8f,18.7f,13.8f,19.5f,20);c.drawPath(q,p);}
            case "mic"->{c.drawRoundRect(9,3,15,14,3,3,p);Path q=new Path();q.moveTo(6.5f,11);q.cubicTo(6.5f,19,17.5f,19,17.5f,11);c.drawPath(q,p);path(c,12,17,12,21);path(c,9,21,15,21);}
            case "clock"->{c.drawCircle(12,12,9,p);path(c,12,6,12,12,16,14);}
            case "message"->{Path q=new Path();q.moveTo(4,4);q.lineTo(20,4);q.quadTo(22,4,22,6);q.lineTo(22,16);q.quadTo(22,18,20,18);q.lineTo(9,18);q.lineTo(4,21);q.lineTo(4,18);q.quadTo(2,18,2,16);q.lineTo(2,6);q.quadTo(2,4,4,4);c.drawPath(q,p);path(c,7,9,17,9);path(c,7,13,13,13);}
            case "wifi"->{c.drawArc(1,4,23,20,225,90,false,p);c.drawArc(5,8,19,20,225,90,false,p);c.drawArc(9,12,15,19,225,90,false,p);c.drawCircle(12,18,1,p);}
            case "settings"->{c.drawCircle(12,12,4,p);for(int i=0;i<8;i++){c.save();c.rotate(i*45,12,12);path(c,12,2,12,5);c.restore();}c.drawCircle(12,12,9,p);}
            case "camera"->{c.drawRoundRect(3,6,21,20,3,3,p);path(c,8,6,9,3.5f,15,3.5f,16,6);c.drawCircle(12,13,4,p);}
            case "calculator"->{c.drawRoundRect(5,2,19,22,2,2,p);path(c,8,6,16,6);path(c,8,11,9,11);path(c,15,11,16,11);path(c,8,15,9,15);path(c,15,15,16,15);path(c,8,19,9,19);path(c,15,19,16,19);}
            case "volume"->{path(c,3,9,7,9,12,5,12,19,7,15,3,15,3,9);c.drawArc(9,6,21,18,-55,110,false,p);}
            case "flash"->{path(c,8,2,16,2,17,6,15,10,15,21,9,21,9,10,7,6,8,2);path(c,7,6,17,6);}
            case "map"->{Path q=new Path();q.moveTo(12,22);q.cubicTo(9,17,4,12,4,8);q.cubicTo(4,1,20,1,20,8);q.cubicTo(20,12,15,17,12,22);c.drawPath(q,p);c.drawCircle(12,8,2.5f,p);}
            case "stop"->{c.drawRoundRect(6,6,18,18,2,2,p);}
            case "send"->{path(c,4,12,20,12);path(c,13,5,20,12,13,19);}
            default->{c.drawCircle(12,12,8,p);path(c,12,7,12,17);path(c,7,12,17,12);}
        }
        c.restore();
    }
    private void path(Canvas c,float...xy){Path q=new Path();q.moveTo(xy[0],xy[1]);for(int i=2;i<xy.length;i+=2)q.lineTo(xy[i],xy[i+1]);c.drawPath(q,p);}
    @Override public void setAlpha(int a){p.setAlpha(a);}
    @Override public void setColorFilter(ColorFilter f){p.setColorFilter(f);}
    @Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
    @Override public int getIntrinsicWidth(){return 24;}
    @Override public int getIntrinsicHeight(){return 24;}
}
