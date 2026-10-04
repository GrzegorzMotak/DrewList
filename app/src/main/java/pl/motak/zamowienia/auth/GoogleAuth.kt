package pl.motak.zamowienia.auth

import android.content.Context
import android.content.Intent
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import kotlinx.coroutines.tasks.await

/**
 * Autoryzacja Google przez AuthorizationClient (Google Identity Services).
 * Wymaga klienta OAuth typu "Android" w Google Cloud (pakiet + SHA-1).
 */
object GoogleAuth {
    const val TASKS_SCOPE = "https://www.googleapis.com/auth/tasks"

    private fun request(): AuthorizationRequest = AuthorizationRequest.builder()
        .setRequestedScopes(listOf(Scope(TASKS_SCOPE), Scope("email")))
        .build()

    /** Może zwrócić wynik z `hasResolution()==true` – wtedy trzeba pokazać zgodę (tylko z Activity). */
    suspend fun authorize(context: Context): AuthorizationResult =
        Identity.getAuthorizationClient(context).authorize(request()).await()

    fun resultFromIntent(context: Context, data: Intent?): AuthorizationResult =
        Identity.getAuthorizationClient(context).getAuthorizationResultFromIntent(data)

    /** Token bez interakcji (np. w WorkManagerze). Null = trzeba zalogować się w aplikacji. */
    suspend fun tokenSilently(context: Context): String? {
        val r = authorize(context.applicationContext)
        return if (r.hasResolution()) null else r.accessToken
    }
}

class NotSignedInException : Exception("Zaloguj się do konta Google w ustawieniach aplikacji")
