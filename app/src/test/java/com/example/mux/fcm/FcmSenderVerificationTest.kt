package com.example.mux.fcm

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The remote-command channel is rejected unless it comes from this app's own project.
 *
 * Every case here is a "fail closed" one: the cost of rejecting a legitimate message is a
 * dropped command, while the cost of accepting a fake one is a third party driving
 * `start_server` / `stop_all` on the device.
 */
class FcmSenderVerificationTest {

    private val projectSenderId = "900085811424"

    @Test
    fun testMatchingSenderIsTrusted() {
        assertTrue(FcmSenderVerification.isTrusted(projectSenderId, projectSenderId))
    }

    @Test
    fun testForeignSenderIsRejected() {
        assertFalse(FcmSenderVerification.isTrusted("123456789", projectSenderId))
    }

    @Test
    fun testNullSenderIsRejected() {
        assertFalse(FcmSenderVerification.isTrusted(null, projectSenderId))
    }

    @Test
    fun testBlankSenderIsRejected() {
        assertFalse(FcmSenderVerification.isTrusted("   ", projectSenderId))
        assertFalse(FcmSenderVerification.isTrusted("", projectSenderId))
    }

    @Test
    fun testMissingProjectSenderIdRejectsEverything() {
        // A build without google-services.json has no sender id; accepting then would mean
        // trusting any payload at all.
        assertFalse(FcmSenderVerification.isTrusted(projectSenderId, null))
        assertFalse(FcmSenderVerification.isTrusted(projectSenderId, ""))
    }
}
