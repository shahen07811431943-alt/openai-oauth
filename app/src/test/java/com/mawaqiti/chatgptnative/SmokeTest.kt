package com.mawaqiti.claudeclient

import org.junit.Assert.assertEquals
import org.junit.Test

class SmokeTest {
    @Test fun apiBaseIsOfficialAnthropicHost() {
        assertEquals("https://api.anthropic.com", MainActivity.API_BASE)
    }
    @Test fun apiVersionHeaderIsDefined() {
        assertEquals("2023-06-01", MainActivity.API_VERSION)
    }
}
