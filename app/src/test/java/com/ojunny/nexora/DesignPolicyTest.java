package com.ojunny.nexora;
import org.junit.Test;
import static org.junit.Assert.*;

public class DesignPolicyTest {
    @Test public void contrastForPrimarySecondaryAndActionText(){
        assertTrue(DesignPolicy.contrast(DesignPolicy.INK,DesignPolicy.BG)>=4.5);
        assertTrue(DesignPolicy.contrast(DesignPolicy.INK,DesignPolicy.PANEL)>=4.5);
        assertTrue(DesignPolicy.contrast(DesignPolicy.INK,DesignPolicy.PANEL_ALT)>=4.5);
        assertTrue(DesignPolicy.contrast(DesignPolicy.MUTED,DesignPolicy.PANEL)>=4.5);
        assertTrue(DesignPolicy.contrast(DesignPolicy.TEAL,DesignPolicy.PANEL)>=4.5);
        assertTrue(DesignPolicy.contrast(DesignPolicy.ACCENT,DesignPolicy.PANEL)>=4.5);
        assertTrue(DesignPolicy.contrast(DesignPolicy.ACCENT_INK,DesignPolicy.TEAL)>=4.5);
    }
    @Test public void lightSurfaceAndTintRemainReadable(){
        assertTrue(DesignPolicy.contrast(DesignPolicy.BG,0xff000000)>15.0);
        assertTrue(DesignPolicy.contrast(DesignPolicy.PANEL,0xff000000)>20.0);
        for(int bg:new int[]{DesignPolicy.TOP,DesignPolicy.BG,DesignPolicy.PANEL,DesignPolicy.PANEL_ALT,DesignPolicy.TINT}){
            for(int fg:new int[]{DesignPolicy.INK,DesignPolicy.MUTED,DesignPolicy.TEAL,DesignPolicy.ACCENT,DesignPolicy.ERROR})
                assertTrue("Contrast "+Integer.toHexString(bg)+"/"+Integer.toHexString(fg),DesignPolicy.contrast(fg,bg)>=4.5);
        }
    }
    @Test public void manualAndSystemThemeSelectionsAndContrast(){
        assertEquals(ThemeMode.SYSTEM,ThemeMode.parse("invalid"));
        assertFalse(ThemeMode.SYSTEM.dark(false));assertTrue(ThemeMode.SYSTEM.dark(true));
        assertFalse(ThemeMode.LIGHT.dark(true));assertTrue(ThemeMode.DARK.dark(false));
        assertEquals(ThemeMode.LIGHT,ThemeMode.parse("LIGHT"));
        for(boolean dark:new boolean[]{false,true}){
            DesignPolicy.Palette p=DesignPolicy.palette(dark);
            for(int bg:new int[]{p.bg(),p.top(),p.panel(),p.panelAlt(),p.tint()})
                for(int fg:new int[]{p.ink(),p.muted(),p.teal(),p.accent(),p.error()})
                    assertTrue("contrast "+dark+" "+Integer.toHexString(bg)+"/"+Integer.toHexString(fg),DesignPolicy.contrast(fg,bg)>=4.5);
            assertTrue(DesignPolicy.contrast(p.teal(),p.accentInk())>=4.5);
        }
    }
    @Test public void compactDockLabelRespectsLargeText(){
        assertEquals("Conexiones",DesignPolicy.dockCaption("Conexiones",320,1f));
        assertEquals("Conex.",DesignPolicy.dockCaption("Conexiones",320,1.3f));
        assertEquals("Conex.",DesignPolicy.dockCaption("Conexiones",390,1.5f));
        assertEquals("Conexiones",DesignPolicy.dockCaption("Conexiones",720,1.3f));
        assertEquals("Mi día",DesignPolicy.dockCaption("Mi día",320,1.3f));
    }
    @Test public void responsiveColumnsWidthAndTouchArea(){
        assertEquals(292,DesignPolicy.contentWidth(320-2*DesignPolicy.margin(320)));
        assertEquals(580,DesignPolicy.contentWidth(900));
        assertEquals(2,DesignPolicy.columns(320,1f));
        assertEquals(1,DesignPolicy.columns(320,1.5f));
        assertEquals(3,DesignPolicy.columns(580,1f));
        assertFalse(DesignPolicy.pair(320,1f));
        assertTrue(DesignPolicy.pair(390,1f));
        assertFalse(DesignPolicy.pair(390,1.4f));
        assertTrue(DesignPolicy.TOUCH_MIN>=48);
    }
}
