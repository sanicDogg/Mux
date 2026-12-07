package com.example.mux.process

import com.example.mux.process.manager.BinaryManager
import com.example.mux.process.manager.BinaryNotFoundException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class BinaryManagerTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var nativeLibDir: File
    private lateinit var binaryManager: BinaryManager

    @Before
    fun setup() {
        tempFolder.create()
        nativeLibDir = tempFolder.newFolder("lib")
        binaryManager = BinaryManager(nativeLibraryDir = nativeLibDir)
    }

    @Test
    fun `findBinary resolves the lib-prefixed shared object name`() {
        val packaged = File(nativeLibDir, "librclone.so").apply { writeText("mock binary") }

        assertEquals(packaged.absolutePath, binaryManager.findBinary("rclone")?.absolutePath)
        assertTrue(binaryManager.isBinaryAvailable("rclone"))
    }

    @Test
    fun `findBinary normalises already-prefixed names`() {
        val packaged = File(nativeLibDir, "librclone.so").apply { writeText("mock binary") }

        assertEquals(packaged.absolutePath, binaryManager.findBinary("librclone.so")?.absolutePath)
    }

    @Test
    fun `findBinary returns null when the binary is not packaged for this ABI`() {
        assertNull(binaryManager.findBinary("rclone"))
        assertFalse(binaryManager.isBinaryAvailable("rclone"))
    }

    @Test
    fun `findBinary returns null when nativeLibraryDir is unavailable`() {
        assertNull(BinaryManager(nativeLibraryDir = null).findBinary("rclone"))
    }

    @Test(expected = BinaryNotFoundException::class)
    fun `requireBinary throws when the binary is missing`() {
        binaryManager.requireBinary("rclone")
    }
}
