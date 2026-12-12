package com.lifetracker.app.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.widget.RemoteViews
import com.lifetracker.app.MainActivity
import com.lifetracker.app.R
import com.lifetracker.app.data.AppDatabase
import com.lifetracker.app.data.FoodSettings
import java.time.LocalDate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** A small native home-screen water tracker. It writes to the same Room row as Food. */
class WaterWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        ids.forEach { update(context, manager, it) }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        when (intent.action) {
            ACTION_ADD -> {
                val amount = intent.getIntExtra(EXTRA_AMOUNT, 0)
                if (amount > 0) {
                    val pending = goAsync()
                    CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                        try {
                            val day = LocalDate.now().toString()
                            val dao = AppDatabase.get(context).foodDao()
                            val current = dao.water(day)?.ml ?: 0
                            dao.setWater(com.lifetracker.app.data.WaterEntity(day, current + amount))
                            updateAll(context)
                        } finally {
                            pending.finish()
                        }
                    }
                }
            }
            ACTION_REFRESH -> updateAll(context)
        }
    }

    companion object {
        const val ACTION_ADD = "com.lifetracker.app.widget.WATER_ADD"
        const val ACTION_REFRESH = "com.lifetracker.app.widget.WATER_REFRESH"
        const val EXTRA_AMOUNT = "amount_ml"

        fun updateAll(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, WaterWidgetProvider::class.java))
            ids.forEach { update(context, manager, it) }
        }

        private fun update(context: Context, manager: AppWidgetManager, id: Int) {
            CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                val day = LocalDate.now().toString()
                val ml = runCatching { AppDatabase.get(context).foodDao().water(day)?.ml ?: 0 }.getOrDefault(0)
                val goal = FoodSettings.waterGoalMl(context).coerceAtLeast(1)
                val glass = FoodSettings.glassMl(context).coerceAtLeast(1)
                val views = RemoteViews(context.packageName, R.layout.widget_water)
                views.setTextViewText(R.id.water_amount, "$ml ml")
                views.setTextViewText(R.id.water_goal, "/ $goal ml")
                views.setTextViewText(R.id.water_percent, "${(ml * 100 / goal).coerceAtMost(100)}% of daily goal")
                views.setProgressBar(R.id.water_progress, 100, (ml * 100 / goal).coerceIn(0, 100), false)
                views.setTextViewText(R.id.water_add_glass, "+$glass ml  Add glass")
                views.setImageViewBitmap(R.id.water_vessel, vesselBitmap(ml.toFloat() / goal))
                views.setOnClickPendingIntent(R.id.water_add_glass, addIntent(context, glass, id * 10 + 1))
                views.setOnClickPendingIntent(R.id.water_add_500, addIntent(context, 500, id * 10 + 2))
                val open = Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                views.setOnClickPendingIntent(R.id.water_open, PendingIntent.getActivity(context, id * 10 + 3, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
                manager.updateAppWidget(id, views)
            }
        }

        private fun addIntent(context: Context, amount: Int, request: Int): PendingIntent {
            val intent = Intent(context, WaterWidgetProvider::class.java).setAction(ACTION_ADD).putExtra(EXTRA_AMOUNT, amount)
            return PendingIntent.getBroadcast(context, request, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        }

        /** Draw a compact glossy vessel into a bitmap so the liquid level follows today's logged amount. */
        private fun vesselBitmap(fraction: Float): Bitmap {
            val width = 240
            val height = 330
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            val shell = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF172B48.toInt(); style = Paint.Style.FILL }
            val outline = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF9CCBFF.toInt(); style = Paint.Style.STROKE; strokeWidth = 7f }
            val liquid = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF27B9F5.toInt(); style = Paint.Style.FILL }
            val shine = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x99FFFFFF.toInt(); style = Paint.Style.STROKE; strokeWidth = 8f; strokeCap = Paint.Cap.ROUND }
            val body = RectF(24f, 65f, 205f, 310f)
            canvas.drawRoundRect(body, 48f, 48f, shell)
            val level = (fraction.coerceIn(0f, 1f) * 220f)
            val top = 300f - level
            val waterPath = Path().apply {
                moveTo(29f, top)
                quadTo(70f, top - 9f, 112f, top)
                quadTo(158f, top + 9f, 200f, top)
                lineTo(200f, 260f)
                quadTo(200f, 306f, 158f, 306f)
                lineTo(70f, 306f)
                quadTo(29f, 306f, 29f, 260f)
                close()
            }
            canvas.save()
            canvas.clipRoundRect(body, 42f, 42f)
            canvas.drawPath(waterPath, liquid)
            canvas.restore()
            canvas.drawRoundRect(body, 48f, 48f, outline)
            canvas.drawRoundRect(RectF(62f, 22f, 165f, 84f), 18f, 18f, shell)
            canvas.drawRoundRect(RectF(62f, 22f, 165f, 84f), 18f, 18f, outline)
            canvas.drawLine(48f, 118f, 67f, 118f, shine)
            canvas.drawLine(48f, 158f, 67f, 158f, shine)
            canvas.drawLine(48f, 198f, 67f, 198f, shine)
            canvas.drawLine(48f, 238f, 67f, 238f, shine)
            canvas.drawLine(48f, 278f, 67f, 278f, shine)
            canvas.drawLine(42f, 100f, 42f, 270f, shine)
            return bitmap
        }
    }
}
