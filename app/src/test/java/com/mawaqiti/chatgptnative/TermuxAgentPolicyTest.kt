package com.mawaqiti.chatgptnative

import org.junit.Assert.*
import org.junit.Test

class TermuxAgentPolicyTest {
    @Test fun normalizesRelativeAndHomePaths() {
        assertEquals(TermuxAgentPolicy.HOME + "/project", TermuxAgentPolicy.normalizeWorkspacePath("project"))
        assertEquals(TermuxAgentPolicy.HOME + "/src", TermuxAgentPolicy.normalizeWorkspacePath("~/src"))
        assertEquals(TermuxAgentPolicy.HOME + "/src", TermuxAgentPolicy.normalizeWorkspacePath("$" + "HOME/src"))
    }

    @Test fun rejectsTraversalAndPathsOutsideWorkspace() {
        assertNull(TermuxAgentPolicy.normalizeWorkspacePath("../escape"))
        assertNull(TermuxAgentPolicy.normalizeWorkspacePath(TermuxAgentPolicy.HOME + "/../other"))
        assertNull(TermuxAgentPolicy.normalizeWorkspacePath("/system/bin"))
        assertNull(TermuxAgentPolicy.normalizeWorkspacePath("/data/local/tmp"))
    }

    @Test fun acceptsOnlyApprovedWorkspaceRoots() {
        assertTrue(TermuxAgentPolicy.isWorkspacePath(TermuxAgentPolicy.HOME + "/project"))
        assertTrue(TermuxAgentPolicy.isWorkspacePath(TermuxAgentPolicy.SHARED + "/Download"))
        assertFalse(TermuxAgentPolicy.isWorkspacePath("/system/etc"))
        assertTrue(TermuxAgentPolicy.isWorkspaceRoot(TermuxAgentPolicy.HOME))
        assertFalse(TermuxAgentPolicy.isWorkspaceRoot(TermuxAgentPolicy.HOME + "/project"))
    }

    @Test fun flagsSensitiveLocations() {
        assertTrue(TermuxAgentPolicy.isSensitivePath(TermuxAgentPolicy.HOME + "/.ssh/id_ed25519"))
        assertTrue(TermuxAgentPolicy.isSensitivePath(TermuxAgentPolicy.HOME + "/project/.env"))
        assertFalse(TermuxAgentPolicy.isSensitivePath(TermuxAgentPolicy.HOME + "/project/README.md"))
    }

    @Test fun approvalCoversDestructivePrivilegeAndOutboundCommands() {
        listOf("rm -rf build", "sudo apt update", "git push origin main", "curl https://example.com").forEach {
            assertTrue("Expected approval for: $it", TermuxAgentPolicy.requiresApproval(it))
        }
        assertFalse(TermuxAgentPolicy.requiresApproval("git status --short"))
        assertFalse(TermuxAgentPolicy.requiresApproval("python --version"))
    }

    @Test fun shellQuotingPreservesEmbeddedQuotes() {
        assertEquals("'abc'", TermuxAgentPolicy.shellQuote("abc"))
        assertEquals("'a'\\''b'", TermuxAgentPolicy.shellQuote("a'b"))
    }

    @Test fun rejectsControlCharactersAndMalformedPaths() {
        assertNull(TermuxAgentPolicy.normalizeWorkspacePath("project" + 10.toChar() + "malicious"))
        assertNull(TermuxAgentPolicy.normalizeWorkspacePath("project" + 13.toChar() + "malicious"))
        assertNull(TermuxAgentPolicy.normalizeWorkspacePath("project" + 0.toChar() + "malicious"))
        assertNull(TermuxAgentPolicy.normalizeWorkspacePath("/storage/emulated/0/../../system"))
    }

    @Test fun workspaceRootAndPathBoundaryChecksAreExact() {
        assertTrue(TermuxAgentPolicy.isWorkspacePath(TermuxAgentPolicy.SHARED))
        assertFalse(TermuxAgentPolicy.isWorkspacePath(TermuxAgentPolicy.SHARED + "evil"))
        assertFalse(TermuxAgentPolicy.isWorkspacePath(TermuxAgentPolicy.HOME + "evil"))
    }

    @Test fun validatesJobIdentifiers() {
        assertTrue(TermuxAgentPolicy.isValidJobId("0123456789abcdef0123456789abcdef"))
        assertFalse(TermuxAgentPolicy.isValidJobId("../etc/passwd"))
        assertFalse(TermuxAgentPolicy.isValidJobId("short"))
    }
}
