package io.github.nowstart.towerbot;

import org.junit.Test;
import static org.junit.Assert.*;

public class IdentityTest {
    @Test public void separatePackage() {
        assertEquals("io.github.nowstart.towerbot", BuildConfig.APPLICATION_ID);
        assertNotEquals("com.nowstart.towerbot", BuildConfig.APPLICATION_ID);
        assertEquals(BuildConfig.APPLICATION_ID, BuildConfig.class.getPackage().getName());
    }

    @Test public void initialVersion() {
        assertEquals(1, BuildConfig.VERSION_CODE);
        assertEquals("0.1.0", BuildConfig.VERSION_NAME);
    }
}
