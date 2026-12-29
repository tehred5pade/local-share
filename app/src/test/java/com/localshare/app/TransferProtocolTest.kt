package com.localshare.app

import com.localshare.app.data.DeviceMode
import com.localshare.app.data.DeviceType
import com.localshare.app.data.PresenceBeacon
import com.localshare.app.data.StagedOffer
import com.localshare.app.network.NetworkUtils
import com.localshare.app.network.TransferClient
import com.localshare.app.network.TransferProtocol
import com.localshare.app.network.TransferServer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class TransferProtocolTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun sanitizeRelativePathBlocksTraversal() {
        val safe = NetworkUtils.sanitizeRelativePath("../../etc/passwd")
        assertEquals("etc/passwd", safe)

        val windows = NetworkUtils.sanitizeRelativePath("Movies\\SubFolder\\clip.mp4")
        assertEquals("Movies/SubFolder/clip.mp4", windows)
    }

    @Test
    fun pushAndPullFolderRoundTripOverLoopback() = runBlocking {
        val sourceRoot = tempFolder.newFolder("source_folder")
        val subDir = File(sourceRoot, "SubAlbum").apply { mkdirs() }
        val file1 = File(sourceRoot, "hello.txt").apply { writeText("Hello Local Share!") }
        val file2Bytes = ByteArray(128 * 1024) { (it % 251).toByte() }
        val file2 = File(subDir, "sample.apk").apply { writeBytes(file2Bytes) }

        val offer: StagedOffer = TransferProtocol.buildStagedOffer(listOf(sourceRoot))
        assertTrue(offer.isFolder)
        assertEquals(2, offer.fileCount)
        assertEquals(file1.length() + file2.length(), offer.totalBytes)

        val pushDestDir = tempFolder.newFolder("push_dest")
        val pullDestDir = tempFolder.newFolder("pull_dest")

        val serverScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        var currentStaged: StagedOffer? = offer
        var currentMode = DeviceMode.WAITING_TO_RECEIVE

        val server = TransferServer(
            port = 0, // ephemeral OS-assigned port
            beaconProvider = {
                PresenceBeacon(
                    id = "server-1",
                    name = "Test Google TV",
                    deviceType = DeviceType.TV,
                    transferPort = 0,
                    mode = currentMode,
                    pendingItemName = currentStaged?.displayName
                )
            },
            destinationDirProvider = { pushDestDir },
            autoAcceptProvider = { true },
            stagedOfferProvider = { currentStaged },
            onIncomingPrompt = { it.onRespond(true) },
            onTransferProgress = {},
            onTransferFinished = {}
        )
        server.start(serverScope)
        delay(250L)
        val boundPort = server.boundPort
        assertTrue("Server must bind an ephemeral port", boundPort > 0)

        try {
            val client = TransferClient()

            // 1. Verify STATUS_QUERY works
            val peer = client.queryPeerStatus("127.0.0.1", boundPort)
            assertNotNull(peer)
            assertEquals("Test Google TV", peer!!.name)
            assertEquals(DeviceMode.WAITING_TO_RECEIVE, peer.mode)

            // 2. Verify PUSH folder transfer works
            val pushResult = client.pushOffer(
                peerIp = "127.0.0.1",
                peerPort = boundPort,
                peerName = "Test Google TV",
                senderName = "Test Phone",
                offer = offer,
                onProgress = {}
            )
            assertTrue("Push should succeed: ${pushResult.errorMessage}", pushResult.isComplete)
            assertEquals(2, pushResult.filesCompleted)

            val receivedFile1 = File(pushDestDir, "source_folder/hello.txt")
            val receivedFile2 = File(pushDestDir, "source_folder/SubAlbum/sample.apk")
            assertTrue(receivedFile1.exists())
            assertTrue(receivedFile2.exists())
            assertEquals("Hello Local Share!", receivedFile1.readText())
            assertArrayEquals(file2Bytes, receivedFile2.readBytes())

            // 3. Verify PULL folder transfer when server is WAITING_TO_SEND
            currentMode = DeviceMode.WAITING_TO_SEND
            val pullResult = client.pullFromPeer(
                peerIp = "127.0.0.1",
                peerPort = boundPort,
                peerName = "Test Google TV",
                requesterName = "Test Phone",
                destinationDir = pullDestDir,
                onProgress = {}
            )
            assertTrue("Pull should succeed: ${pullResult.errorMessage}", pullResult.isComplete)
            assertEquals(2, pullResult.filesCompleted)
            assertEquals("Hello Local Share!", File(pullDestDir, "source_folder/hello.txt").readText())
            assertArrayEquals(file2Bytes, File(pullDestDir, "source_folder/SubAlbum/sample.apk").readBytes())
        } finally {
            server.stop()
            serverScope.cancel()
        }
    }
}
