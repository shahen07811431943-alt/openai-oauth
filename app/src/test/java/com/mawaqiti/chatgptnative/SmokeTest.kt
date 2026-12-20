package com.mawaqiti.chatgptnative

import org.junit.Assert.assertEquals
import org.junit.Test

class SmokeTest {
    @Test fun oauthClientIdIsMainClient() {
        assertEquals("app_EMoamEEZ73f0CkXaXp7hrann", MainActivity.CLIENT_ID)
    }
    @Test fun codexBaseUsesMainBackend() {
        assertEquals("https://chatgpt.com/backend-api/codex", MainActivity.CODEX_BASE)
    }
}
