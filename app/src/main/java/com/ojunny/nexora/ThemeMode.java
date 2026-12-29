package com.ojunny.nexora;

/** Stable persisted appearance preference, independent of account credentials. */
enum ThemeMode {
    SYSTEM("Sistema"), LIGHT("Claro"), DARK("Oscuro");
    final String label;
    ThemeMode(String label){this.label=label;}
    static ThemeMode parse(String stored){
        if(stored==null)return SYSTEM;
        try{return valueOf(stored);}catch(IllegalArgumentException e){return SYSTEM;}
    }
    boolean dark(boolean systemDark){return this==DARK||(this==SYSTEM&&systemDark);}
}
