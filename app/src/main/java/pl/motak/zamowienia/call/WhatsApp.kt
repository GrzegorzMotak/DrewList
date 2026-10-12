package pl.motak.zamowienia.call

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import pl.motak.zamowienia.data.InvoiceMessage
import pl.motak.zamowienia.data.Order
import pl.motak.zamowienia.data.Prefs
import pl.motak.zamowienia.data.Prices

/** „Wyślij fakturę”: WhatsApp (zwykły albo Business) z gotową wiadomością do sekretarki; wysyła użytkownik. */
object WhatsApp {
    fun sendInvoice(ctx: Context, o: Order) {
        val prefs = Prefs(ctx)
        val num = InvoiceMessage.waNumber(prefs.secretaryNumber)
        if (num == null) {
            Toast.makeText(ctx, "Ustaw numer sekretarki (WhatsApp) w Ustawieniach > Rozliczenie", Toast.LENGTH_LONG).show()
            return
        }
        send(ctx, num, InvoiceMessage.forOrder(o, Prices.from(prefs)))
    }

    fun send(ctx: Context, number: String, text: String) {
        val uri = Uri.parse("https://wa.me/$number?text=" + Uri.encode(text))
        for (pkg in listOf("com.whatsapp", "com.whatsapp.w4b")) {
            try {
                ctx.startActivity(Intent(Intent.ACTION_VIEW, uri).setPackage(pkg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return
            } catch (_: ActivityNotFoundException) { }
        }
        // brak WhatsApp: zwykłe udostępnianie tekstu
        val share = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
        try {
            ctx.startActivity(Intent.createChooser(share, "Wyślij fakturę").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(ctx, "Brak aplikacji do wysłania wiadomości", Toast.LENGTH_LONG).show()
        }
    }
}
