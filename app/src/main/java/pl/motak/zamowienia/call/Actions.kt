package pl.motak.zamowienia.call

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.widget.Toast
import pl.motak.zamowienia.data.PhoneUtils

/** Szybkie akcje kierowcy: dzwonienie i nawigacja. */
object Actions {
    fun dial(ctx: Context, phone: String) {
        val number = PhoneUtils.toE164(phone) ?: phone
        val direct = ctx.checkSelfPermission(Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED
        val i = Intent(if (direct) Intent.ACTION_CALL else Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(number)))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try { ctx.startActivity(i) } catch (e: Exception) {
            try { ctx.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(number))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            catch (_: Exception) { Toast.makeText(ctx, "Nie można otworzyć telefonu", Toast.LENGTH_SHORT).show() }
        }
    }

    /** v1.64: pokazuje adres w aplikacji map (geo:), a gdy brak – Google Maps w przeglądarce. Pusty adres – nic. */
    fun showOnMap(ctx: Context, address: String?) {
        val a = address?.trim().orEmpty()
        if (a.isEmpty()) return
        val q = Uri.encode(a)
        val attempts = listOf(
            Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=$q")),
            Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/maps/search/?api=1&query=$q")),
        )
        for (i in attempts) {
            try {
                ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return
            } catch (_: ActivityNotFoundException) {
            } catch (_: SecurityException) {
            }
        }
        Toast.makeText(ctx, "Brak aplikacji map", Toast.LENGTH_SHORT).show()
    }

    /** Nawigacja Google Maps; gdy brak Map – dowolna aplikacja map (geo:), a na końcu przeglądarka. */
    fun navigate(ctx: Context, address: String) {
        val q = Uri.encode(address)
        val attempts = listOf(
            Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=$q")).setPackage("com.google.android.apps.maps"),
            Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=$q")),
            Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/maps/dir/?api=1&destination=$q&travelmode=driving")),
        )
        for (i in attempts) {
            try {
                ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return
            } catch (_: ActivityNotFoundException) {
            } catch (_: SecurityException) {
            }
        }
        Toast.makeText(ctx, "Brak aplikacji do nawigacji", Toast.LENGTH_SHORT).show()
    }
}
