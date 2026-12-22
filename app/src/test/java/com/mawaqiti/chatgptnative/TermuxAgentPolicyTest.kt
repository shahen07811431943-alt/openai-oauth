package com.mawaqiti.chatgptnative

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TermuxAgentPolicyTest {
    @Test fun blankWorkspaceDefaultsToTermuxHome() {
        assertEquals(TermuxAgentPolicy.HOME, TermuxAgentPolicy.normalizeWorkspacePath("  "))
    }

    @Test fun relativeAndHomeAliasesResolveInsideTermuxHome() {
        assertEquals(TermuxAgentPolicy.HOME + "/project", TermuxAgentPolicy.normalizeWorkspacePath("project"))
        assertEquals(TermuxAgentPolicy.HOME + "/project", TermuxAgentPolicy.normalizeWorkspacePath("~/project"))
        assertEquals(TermuxAgentPolicy.HOME + "/project", TermuxAgentPolicy.normalizeWorkspacePath("$" + "HOME/project"))
    }

    @Test fun sharedStoragePathsAreAccepted() {
        assertEquals(TermuxAgentPolicy.SHARED + "/Documents", TermuxAgentPolicy.normalizeWorkspacePath(TermuxAgentPolicy.SHARED + "/Documents"))
        assertEquals("/sdcard/Documents", TermuxAgentPolicy.normalizeWorkspacePath("/sdcard/Documents"))
    }

    @Test fun traversalAndControlCharactersAreRejected() {
        assertNull(TermuxAgentPolicy.normalizeWorkspacePath("../outside"))
        assertNull(TermuxAgentPolicy.normalizeWorkspacePath("project/../outside"))
        assertNull(TermuxAgentPolicy.normalizeWorkspacePath(TermuxAgentPolicy.SHARED + "/../private"))
        assertNull(TermuxAgentPolicy.normalizeWorkspacePath("project\u0000name"))
        assertNull(TermuxAgentPolicy.normalizeWorkspacePath("project\nname"))
    }

    @Test fun pathsOutsideApprovedRootsAreRejected() {
        assertNull(TermuxAgentPolicy.normalizeWorkspacePath("/data/local/tmp"))
        assertNull(TermuxAgentPolicy.normalizeWorkspacePath("/system"))
    }

    @Test fun workspaceRootsCannotBeConfusedWithNestedDirectories() {
        assertTrue(TermuxAgentPolicy.isWorkspaceRoot(TermuxAgentPolicy.HOME))
        assertTrue(TermuxAgentPolicy.isWorkspaceRoot(TermuxAgentPolicy.SHARED))
        assertFalse(TermuxAgentPolicy.isWorkspaceRoot(TermuxAgentPolicy.HOME + "/project"))
    }

    @Test fun credentialLikePathsAreMarkedSensitive() {
        assertTrue(TermuxAgentPolicy.isSensitivePath(TermuxAgentPolicy.HOME + "/.ssh/id_ed25519"))
        assertTrue(TermuxAgentPolicy.isSensitivePath(TermuxAgentPolicy.HOME + "/project/.env"))
        assertTrue(TermuxAgentPolicy.isSensitivePath(TermuxAgentPolicy.SHARED + "/backup/credentials.json"))
        assertFalse(TermuxAgentPolicy.isSensitivePath(TermuxAgentPolicy.HOME + "/project/README.md"))
    }

    @Test fun destructivePrivilegeAndOutboundCommandsRequireApproval() {
        assertTrue(TermuxAgentPolicy.requiresApproval("rm -rf build"))
        assertTrue(TermuxAgentPolicy.requiresApproval("sudo apt update"))
        assertTrue(TermuxAgentPolicy.requiresApproval("git push origin main"))
        assertTrue(TermuxAgentPolicy.requiresApproval("curl https://example.com"))
        assertFalse(TermuxAgentPolicy.requiresApproval("git status --short"))
        assertFalse(TermuxAgentPolicy.requiresApproval("./gradlew test"))
    }

    @Test fun jobIdentifiersMustBeThirtyTwoHexCharacters() {
        assertTrue(TermuxAgentPolicy.isValidJobId("0123456789abcdef0123456789ABCDEF"))
        assertFalse(TermuxAgentPolicy.isValidJobId("../etc/passwd"))
        assertFalse(TermuxAgentPolicy.isValidJobId("short"))
    }
}
