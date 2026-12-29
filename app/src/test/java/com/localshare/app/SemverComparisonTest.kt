package com.localshare.app

import com.localshare.app.updater.GitHubUpdater
import org.junit.Assert.assertTrue
import org.junit.Test

class SemverComparisonTest {

    @Test
    fun detectsNewerVersionsCorrectly() {
        assertTrue(GitHubUpdater.compareVersions("v1.0.1", "1.0.0") > 0)
        assertTrue(GitHubUpdater.compareVersions("1.1.0", "1.0.9") > 0)
        assertTrue(GitHubUpdater.compareVersions("v2.0.0", "1.9.9") > 0)
        assertTrue(GitHubUpdater.compareVersions("v1.0.0", "1.0.0") == 0)
        assertTrue(GitHubUpdater.compareVersions("v0.9.9", "1.0.0") < 0)
    }
}
