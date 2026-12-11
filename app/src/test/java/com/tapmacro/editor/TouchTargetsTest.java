package com.tapmacro.editor;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

public class TouchTargetsTest {

    @Test
    public void keepsNearestToAnchor() {
        List<float[]> pts = new ArrayList<>();
        for (int i = 0; i < 400; i++) pts.add(new float[]{i * 10, 0});
        List<float[]> kept = TouchTargets.nearest(pts, new float[]{2000, 0}, TouchTargets.MAX);
        assertEquals(300, kept.size());
        assertEquals(2000f, kept.get(0)[0], 0.01f);
        for (float[] p : kept) assertEquals(true, Math.abs(p[0] - 2000) <= 1500);
    }
}
