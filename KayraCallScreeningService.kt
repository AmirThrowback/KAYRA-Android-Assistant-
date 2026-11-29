package com.kayra.assistant.service

import android.telecom.Call
import android.telecom.CallScreeningService
import android.telephony.SmsManager

class KayraCallScreeningService : CallScreeningService() {

    override fun onScreenCall(callDetails: Call.Details) {
        if (!isBusyModeEnabled) {
            respondToCall(callDetails, CallResponse.Builder().build())
            return
        }

        val response = CallResponse.Builder()
            .setDisallowCall(true)
            .setRejectCall(true)
            .setSkipCallLog(false)
            .setSkipNotification(false)
            .build()

        respondToCall(callDetails, response)

        val number = callDetails.handle?.schemeSpecificPart
        if (!number.isNullOrBlank()) {
            runCatching {
                @Suppress("DEPRECATION")
                SmsManager.getDefault().sendTextMessage(number, null, autoReplyMessage, null, null)
            }
        }
    }

    companion object {
        @Volatile
        var isBusyModeEnabled: Boolean = false

        @Volatile
        var autoReplyMessage: String = "Hey! I'm currently unavailable. KAYRA AI took a note and I'll call you back soon."
    }
}
