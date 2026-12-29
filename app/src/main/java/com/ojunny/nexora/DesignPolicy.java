package com.ojunny.nexora;

/** Pure visual tokens and responsive constraints shared by all native screens. */
final class DesignPolicy {
    static final int BG=0xfff4f7f3, PANEL=0xffffffff, PANEL_ALT=0xfff0f5f1, BORDER=0xffcbd9d1;
    static final int INK=0xff172f29,MUTED=0xff4e655d,TEAL=0xff096d56,ACCENT=0xff405d98,ACCENT_INK=0xffffffff;
    static final int TOP=0xfffbfcfa, TINT=0xffe1f1e8, TINT_BORDER=0xffb9d8c6, ERROR=0xffa42e28;
    record Palette(int bg,int panel,int panelAlt,int border,int ink,int muted,int teal,int accent,int accentInk,
        int top,int tint,int tintBorder,int error,int ripple){}
    private static final Palette LIGHT=new Palette(BG,PANEL,PANEL_ALT,BORDER,INK,MUTED,TEAL,ACCENT,ACCENT_INK,TOP,TINT,TINT_BORDER,ERROR,0x19096d56);
    private static final Palette DARK=new Palette(0xff101917,0xff1b2925,0xff22332e,0xff42534b,0xfff0f5f1,0xffb8c9c0,
        0xff86e1c4,0xffb4c4f3,0xff10251f,0xff14221e,0xff253d34,0xff416456,0xffffbdaf,0x3386e1c4);
    static Palette palette(boolean dark){return dark?DARK:LIGHT;}
    static final int TOUCH_MIN=48, MAX_CONTENT=580;
    static int margin(int width){return width<=350?14:width<=550?18:24;}
    static int contentWidth(int available){return Math.min(MAX_CONTENT,Math.max(1,available));}
    static int columns(int width,float fontScale){if(fontScale>1.3f&&width<540)return 1;return width>=540&&fontScale<=1.3f?3:2;}
    static String dockCaption(String label,int width,float fontScale){
        if("Conexiones".equals(label)&&((width<=350&&fontScale>=1.2f)||(width<=390&&fontScale>=1.4f)||(fontScale>=1.8f&&width<=540)))return "Conex.";
        return label;
    }
    static boolean pair(int width,float fontScale){return width>=390&&fontScale<=1.15f;}
    static double contrast(int first,int second){double a=luminance(first),b=luminance(second);return (Math.max(a,b)+0.05)/(Math.min(a,b)+0.05);}
    private static double luminance(int c){return 0.2126*linear((c>>16)&255)+0.7152*linear((c>>8)&255)+0.0722*linear(c&255);}
    private static double linear(int v){double s=v/255.0;return s<=.04045?s/12.92:Math.pow((s+.055)/1.055,2.4);}
}
