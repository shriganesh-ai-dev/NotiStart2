package com.shri.notistart2

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.os.Build
import android.util.TypedValue
import android.widget.RemoteViews
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.toBitmap
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlin.math.roundToInt

object NotificationHelper {
    private const val CHANNEL_ID = "NOTISTART_CH"
    private const val NOTIFICATION_ID = 1001

    private fun getResizedIcon(context: Context, drawable: Drawable): Bitmap {
        val density = context.resources.displayMetrics.density
        val sizePx = (40 * density).roundToInt()
        return drawable.toBitmap(width = sizePx, height = sizePx, config = Bitmap.Config.ARGB_8888)
    }

    private fun getFolderBitmap(context: Context): Bitmap {
        val drawable = ContextCompat.getDrawable(context, R.drawable.ic_folder)!!
        val density = context.resources.displayMetrics.density
        val sizePx = (40 * density).roundToInt()
        val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        drawable.setBounds(0, 0, canvas.width, canvas.height)
        drawable.draw(canvas)
        return bitmap
    }

    fun buildNotification(context: Context): Notification? {
        val prefs = context.getSharedPreferences("NotiStartPrefs", Context.MODE_PRIVATE)
        val json = prefs.getString("rows", null) ?: return null

        val type = object : TypeToken<List<List<AppItem>>>() {}.type
        val rows: List<List<AppItem>> = try {
            Gson().fromJson(json, type)
        } catch (e: Exception) { return null }

        // Load custom colors and text size
        val bgColor = prefs.getInt("bgColor", android.graphics.Color.TRANSPARENT)
        val textColor = prefs.getInt("textColor", android.graphics.Color.WHITE)
        val divColor = prefs.getInt("divColor", android.graphics.Color.parseColor("#666666"))
        val textSize = prefs.getFloat("textSize", 10f)

        val pm = context.packageManager

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Launcher Notifications",
                NotificationManager.IMPORTANCE_MAX
            ).apply {
                setSound(null, null)
                enableVibration(false)
            }
            context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }

        val mainView = RemoteViews(context.packageName, R.layout.notif_main)
        mainView.removeAllViews(R.id.notif_main_container)
        mainView.setInt(R.id.notif_main_container, "setBackgroundColor", bgColor)

        for ((rowIndex, row) in rows.withIndex()) {
            val validItemsWithIndex = row.mapIndexed { index, appItem -> Pair(index, appItem) }
                .filter { it.second.isFolder || it.second.packageName.isNotEmpty() }

            if (validItemsWithIndex.isEmpty()) continue

            val rowView = RemoteViews(context.packageName, R.layout.notif_row)

            for (i in validItemsWithIndex.indices) {
                val originalColIndex = validItemsWithIndex[i].first
                val item = validItemsWithIndex[i].second
                val slotView = RemoteViews(context.packageName, R.layout.notif_slot)

                // Apply dynamic Text Color and Text Size
                slotView.setTextColor(R.id.slot_text, textColor)
                slotView.setTextViewTextSize(R.id.slot_text, TypedValue.COMPLEX_UNIT_SP, textSize)

                if (item.isFolder) {
                    slotView.setImageViewBitmap(R.id.slot_icon, getFolderBitmap(context))
                    slotView.setTextViewText(R.id.slot_text, item.folderName)

                    val popupIntent = Intent(context, FolderPopupActivity::class.java).apply {
                        putExtra("folder_name", item.folderName)
                        putStringArrayListExtra("folder_apps", ArrayList(item.apps))
                        putExtra("row_index", rowIndex)
                        putExtra("col_index", originalColIndex)
                    }
                    val pi = PendingIntent.getActivity(
                        context,
                        item.hashCode(),
                        popupIntent,
                        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                    )
                    slotView.setOnClickPendingIntent(R.id.slot_container, pi)
                } else {
                    try {
                        val appInfo = pm.getApplicationInfo(item.packageName, 0)
                        slotView.setImageViewBitmap(R.id.slot_icon, getResizedIcon(context, pm.getApplicationIcon(appInfo)))
                        slotView.setTextViewText(R.id.slot_text, pm.getApplicationLabel(appInfo).toString())

                        val intent = pm.getLaunchIntentForPackage(item.packageName)
                        if (intent != null) {
                            val pi = PendingIntent.getActivity(context, item.packageName.hashCode(), intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
                            slotView.setOnClickPendingIntent(R.id.slot_container, pi)
                        }
                    } catch (e: Exception) { e.printStackTrace() }
                }

                rowView.addView(R.id.notif_row_container, slotView)

                if (i < validItemsWithIndex.size - 1) {
                    val divider = RemoteViews(context.packageName, R.layout.notif_divider)
                    divider.setInt(R.id.divider_view, "setBackgroundColor", divColor)
                    rowView.addView(R.id.notif_row_container, divider)
                }
            }
            mainView.addView(R.id.notif_main_container, rowView)
        }

        return NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_sort_by_size)
            .setCustomContentView(mainView)
            .setCustomBigContentView(mainView)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .build()
    }

    fun startNotificationService(context: Context) {
        val intent = Intent(context, NotiStartService::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.startForegroundService(intent)
        } else {
            context.startService(intent)
        }
    }

    fun stopNotificationService(context: Context) {
        val intent = Intent(context, NotiStartService::class.java)
        context.stopService(intent)
    }
}
