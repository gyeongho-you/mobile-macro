package com.tapmacro;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class KeyBindingsTest {

    @Test
    public void defaultIsVolumeStop() {
        KeyBindings b = KeyBindings.parse(KeyBindings.DEFAULT);
        assertEquals(KeyBindings.Action.STOP, b.actionFor(24));
        assertEquals(KeyBindings.Action.STOP, b.actionFor(25));
        assertEquals(KeyBindings.Action.NONE, b.actionFor(85));
    }

    @Test
    public void roundTripAndSkipBroken() {
        KeyBindings b = KeyBindings.parse("24:PAUSE,abc,85:STOP,90:WHAT,-1:STOP,25:NONE");
        assertEquals(3, b.map.size());
        assertEquals("24:PAUSE,85:STOP,25:NONE", b.join());
        assertEquals(KeyBindings.Action.PAUSE, KeyBindings.parse(b.join()).actionFor(24));
    }
}
