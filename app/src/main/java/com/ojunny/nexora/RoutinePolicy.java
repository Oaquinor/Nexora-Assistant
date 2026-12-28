package com.ojunny.nexora;

import java.util.List;

/** Closed local vocabulary. No AI output or arbitrary intents can execute a routine. */
final class RoutinePolicy {
    static final int MAX_STEPS=5, MAX_ROUTINES=20;
    record Step(String type,String value){
        Step { validate(type,value); }
    }
    static void validate(String type,String value){
        if(type==null||value==null)throw new IllegalArgumentException("Paso no válido.");
        switch(type){
            case "volume" -> { if(!java.util.Arrays.asList("20","50","80").contains(value))throw new IllegalArgumentException("Volumen no válido."); }
            case "task" -> { if(value.trim().isEmpty()||value.length()>200)throw new IllegalArgumentException("Escribe una tarea de hasta 200 caracteres."); }
            case "open" -> { if(!java.util.Arrays.asList("wifi","bluetooth","calendar","calculator","battery").contains(value))throw new IllegalArgumentException("Aplicación no permitida."); }
            default -> throw new IllegalArgumentException("Paso no permitido.");
        }
    }
    static String name(String value){
        if(value==null||value.trim().isEmpty()||value.trim().length()>60)throw new IllegalArgumentException("Nombre de 1 a 60 caracteres.");
        return value.trim();
    }
    static List<Step> plan(List<Step> steps){
        if(steps==null||steps.isEmpty()||steps.size()>MAX_STEPS)throw new IllegalArgumentException("Añade entre 1 y 5 pasos.");
        for(int i=0;i<steps.size();i++){
            Step s=steps.get(i);validate(s.type(),s.value());
            if(s.type().equals("open")&&i!=steps.size()-1)throw new IllegalArgumentException("Abrir una app o ajuste solo puede ser el último paso.");
        }
        return java.util.Collections.unmodifiableList(new java.util.ArrayList<>(steps));
    }
    static String label(Step step){
        return switch(step.type()){
            case "volume" -> "Volumen multimedia al "+step.value()+"%";
            case "task" -> "Añadir tarea: "+step.value();
            case "open" -> "Abrir "+switch(step.value()){
                case "wifi"->"Wi-Fi";case "bluetooth"->"Bluetooth";case "calendar"->"calendario";case "calculator"->"calculadora";default->"ahorro de batería";
            };
            default -> throw new IllegalArgumentException();
        };
    }
    /** One foreground execution; terminal states cannot replay steps. */
    static final class Run {
        private final List<Step> steps;
        private int index=0;
        private boolean stopped=false,failed=false,executing=false;
        Run(List<Step> steps){this.steps=plan(steps);}
        int completed(){return index;} int size(){return steps.size();}
        Step current(){return active()?steps.get(index):null;}
        boolean active(){return index<steps.size()&&!stopped&&!failed;}
        boolean stopped(){return stopped;} boolean failed(){return failed;}
        boolean begin(int expected){if(!active()||executing||expected!=index)return false;executing=true;return true;}
        void finish(boolean success){if(!executing)return;executing=false;if(success)index++;else failed=true;}
        void stop(){if(active()){stopped=true;executing=false;}}
    }
}
