package pl.motak.zamowienia

import android.app.Notification
import android.app.NotificationManager
import pl.motak.zamowienia.call.LockDiag
import org.junit.Assert.*
import org.junit.Test

class LockDiagTest {
    @Test fun okChannel() = assertNull(LockDiag.channelProblem(NotificationManager.IMPORTANCE_HIGH, Notification.VISIBILITY_PUBLIC))
    @Test fun unspecifiedVisibilityOk() = assertNull(LockDiag.channelProblem(NotificationManager.IMPORTANCE_HIGH, -1000))
    @Test fun disabled() = assertNotNull(LockDiag.channelProblem(NotificationManager.IMPORTANCE_NONE, Notification.VISIBILITY_PUBLIC))
    @Test fun lowImportance() = assertNotNull(LockDiag.channelProblem(NotificationManager.IMPORTANCE_LOW, Notification.VISIBILITY_PUBLIC))
    @Test fun secret() = assertNotNull(LockDiag.channelProblem(NotificationManager.IMPORTANCE_HIGH, Notification.VISIBILITY_SECRET))
    @Test fun labels() = assertEquals("wysoka", LockDiag.importanceLabel(NotificationManager.IMPORTANCE_HIGH))
}
