package com.ojunny.nexora;

import android.content.Context;
import android.graphics.*;
import android.view.View;

/** Quiet, flat brand mark. No glow, simulated listening, or idle animation. */
final class NexoraOrb extends View {
    private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final DesignPolicy.Palette palette;
    NexoraOrb(Context ctx,DesignPolicy.Palette palette){super(ctx);this.palette=palette;setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);}
    @Override protected void onDraw(Canvas c){
        super.onDraw(c);float radius=Math.min(getWidth(),getHeight())*.43f;
        if(radius<=0)return;
        c.save();c.translate(getWidth()/2f,getHeight()/2f);c.scale(radius/38f,radius/38f);
        p.setStyle(Paint.Style.FILL);p.setColor(palette.tint());c.drawCircle(0,0,38,p);
        p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(1.1f);p.setColor(palette.tintBorder());c.drawCircle(0,0,37,p);
        Path mark=new Path();mark.moveTo(-16,16);mark.lineTo(-16,-6);mark.cubicTo(-16,-17,-8,-18,-2,-8);mark.lineTo(9,9);mark.cubicTo(16,19,20,13,20,3);mark.lineTo(20,-16);
        p.setStrokeWidth(6.4f);p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeJoin(Paint.Join.ROUND);p.setColor(palette.teal());c.drawPath(mark,p);
        p.setStyle(Paint.Style.FILL);p.setColor(palette.accent());c.drawCircle(20,-23,2.6f,p);c.restore();
    }
}
