package ru.mtuci.drivenext.core.settings

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import ru.mtuci.drivenext.MainActivity
import ru.mtuci.drivenext.R
import ru.mtuci.drivenext.domain.model.Booking
import java.time.Instant

object BookingReminders {
    private const val CHANNEL = "drivenext_booking_reminders"
    private fun prefs(c: Context) = c.getSharedPreferences("drivenext_reminders", Context.MODE_PRIVATE)
    private fun alarm(c: Context) = requireNotNull(c.getSystemService(AlarmManager::class.java))
    private fun intent(c: Context, id: String) = Intent(c, BookingReminderReceiver::class.java).setData(Uri.parse("drivenext://reminder/$id")).putExtra("id", id)
    private fun pending(c: Context, id: String, flags: Int) = PendingIntent.getBroadcast(c,0,intent(c,id),flags or PendingIntent.FLAG_IMMUTABLE)
    fun permitted(c: Context): Boolean = (Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(c, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) && NotificationManagerCompat.from(c).areNotificationsEnabled()
    @Synchronized fun clear(c: Context) {
        prefs(c).getStringSet("ids", emptySet()).orEmpty().forEach { id -> pending(c,id,PendingIntent.FLAG_NO_CREATE)?.let { alarm(c).cancel(it); it.cancel() } }
        prefs(c).edit().remove("ids").apply()
    }
    @Synchronized fun sync(c: Context, bookings: List<Booking>) {
        clear(c)
        if (!AppSettings.notifications(c) || !permitted(c)) return
        val now = Instant.now()
        val fired = prefs(c).getStringSet("fired", emptySet()).orEmpty()
        val future = bookings.filter { it.status == "approved" && it.start.isAfter(now) && it.id.toString() !in fired }
        val ids = future.map { it.id.toString() }.toSet()
        prefs(c).edit().putStringSet("ids", ids).apply()
        for (booking in future) {
            val whenMs = maxOf(now.toEpochMilli()+1000, booking.start.minusSeconds(3600).toEpochMilli())
            pending(c,booking.id.toString(),PendingIntent.FLAG_UPDATE_CURRENT)?.let { alarm(c).setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,whenMs,it) }
        }
    }
    @Synchronized fun notify(c: Context, id: String) {
        val ids = prefs(c).getStringSet("ids", emptySet()).orEmpty()
        if (id !in ids || !AppSettings.notifications(c) || !permitted(c)) return
        val fired = prefs(c).getStringSet("fired", emptySet()).orEmpty()
        prefs(c).edit().putStringSet("ids", ids - id).putStringSet("fired", fired + id).apply()
        val manager = requireNotNull(c.getSystemService(NotificationManager::class.java))
        manager.createNotificationChannel(NotificationChannel(CHANNEL,"Напоминания о бронировании",NotificationManager.IMPORTANCE_DEFAULT))
        val open = PendingIntent.getActivity(c,0,Intent(c,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP),PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val notification = NotificationCompat.Builder(c,CHANNEL).setSmallIcon(R.drawable.ic_lab3_bell).setContentTitle("DriveNext — аренда автомобиля").setContentText("Скоро начало аренды. Проверьте свои бронирования.").setContentIntent(open).setAutoCancel(true).build()
        if (permitted(c)) manager.notify(id.hashCode(), notification)
    }
}
class BookingReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) { intent.getStringExtra("id")?.let { BookingReminders.notify(context,it) } }
}
