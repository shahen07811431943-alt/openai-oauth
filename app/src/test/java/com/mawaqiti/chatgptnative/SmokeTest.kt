package com.mawaqiti.chatgptnative

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SmokeTest {
    @Test fun oauthClientIdIsMainClient() {
        assertEquals("app_EMoamEEZ73f0CkXaXp7hrann", MainActivity.CLIENT_ID)
    }
    @Test fun codexBaseUsesMainBackend() {
        assertEquals("https://chatgpt.com/backend-api/codex", MainActivity.CODEX_BASE)
    }
    @Test fun relativeWorkspacePathsResolveInsideTermuxHome() {
        assertEquals(TermuxAgentPolicy.HOME + "/projects/demo", TermuxAgentPolicy.normalizeWorkspacePath("projects/demo"))
    }
    @Test fun parentTraversalIsRejected() {
        assertNull(TermuxAgentPolicy.normalizeWorkspacePath("../private"))
        assertNull(TermuxAgentPolicy.normalizeWorkspacePath(TermuxAgentPolicy.HOME + "/../../etc"))
    }
    @Test fun sharedStorageIsAnAllowedWorkspace() {
        assertEquals("/storage/emulated/0/Download", TermuxAgentPolicy.normalizeWorkspacePath("/storage/emulated/0/Download"))
    }
    @Test fun workspaceRootsAreNotDeletable() {
        assertEquals(true, TermuxAgentPolicy.isWorkspaceRoot(TermuxAgentPolicy.HOME))
        assertEquals(false, TermuxAgentPolicy.isWorkspaceRoot(TermuxAgentPolicy.HOME + "/project"))
    }
    @Test fun sensitivePathsAreRecognized() {
        assertEquals(true, TermuxAgentPolicy.isSensitivePath(TermuxAgentPolicy.HOME + "/.ssh/id_ed25519"))
        assertEquals(true, TermuxAgentPolicy.isSensitivePath(TermuxAgentPolicy.HOME + "/project/.env"))
    }
    @Test fun destructiveAndOutboundCommandsRequireApproval() {
        assertEquals(true, TermuxAgentPolicy.requiresApproval("rm -rf project"))
        assertEquals(true, TermuxAgentPolicy.requiresApproval("bash -c '$(rm -rf project)'"))
        assertEquals(true, TermuxAgentPolicy.requiresApproval("git push origin main"))
        assertEquals(true, TermuxAgentPolicy.requiresApproval("curl https://example.com"))
        assertEquals(false, TermuxAgentPolicy.requiresApproval("python --version"))
    }
    @Test fun jobIdsMustBeThirtyTwoHexCharacters() {
        assertEquals(true, TermuxAgentPolicy.isValidJobId("0123456789abcdef0123456789abcdef"))
        assertEquals(false, TermuxAgentPolicy.isValidJobId("../etc/passwd"))
    }
}
