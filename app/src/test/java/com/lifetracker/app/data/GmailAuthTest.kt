package com.lifetracker.app.data

import com.google.android.gms.auth.api.identity.AuthorizationRequest
import org.junit.Assert.assertEquals
import org.junit.Test

class GmailAuthTest {
    @Test
    fun addingAnAccountRequestsGoogleAccountSelection() {
        assertEquals(
            AuthorizationRequest.Prompt.SELECT_ACCOUNT,
            GmailAuth.accountSelectionPrompt(chooseAccount = true),
        )
    }

    @Test
    fun reconnectingAnAccountDoesNotRequestAccountSelection() {
        assertEquals(
            AuthorizationRequest.Prompt.NOT_SET,
            GmailAuth.accountSelectionPrompt(chooseAccount = false),
        )
    }
}
