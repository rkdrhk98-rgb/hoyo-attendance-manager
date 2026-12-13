package com.example.hoyoattendance

import android.Manifest
import android.app.Activity
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.*
import androidx.work.*
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

private const val PREFS = "hoyo_prefs"
private const val CHANNEL_ID = "daily_checkin_reminder"
private const val WORK_NAME = "daily_checkin_reminder"

class MainActivity : Activity() {
    private val games = listOf("원신", "붕괴: 스타레일", "젠레스 존 제로")
    private val prefs by lazy { getSharedPreferences(PREFS, Context.MODE_PRIVATE) }
    private lateinit var statusLabels: MutableMap<String, TextView>
    private lateinit var reminderLabel: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        createNotificationChannel()
        requestNotificationPermissionIfNeeded()
        render()
    }

    private fun render() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(24), dp(20), dp(20))
            setBackgroundColor(0xFFF7F8FA.toInt())
        }

        val scroll = ScrollView(this)
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        scroll.addView(content)

        val title = TextView(this).apply {
            text = "HoYo 출석 매니저"
            textSize = 25f
            setTextColor(0xFF20242C.toInt())
            typeface = android.graphics.Typeface.DEFAULT_BOLD
        }
        content.addView(title)
        content.addView(TextView(this).apply {
            text = "매일 출석을 잊지 않도록 도와드려요."
            textSize = 14f
            setTextColor(0xFF737984.toInt())
            setPadding(0, dp(6), 0, dp(20))
        })

        val statusTitle = sectionTitle("오늘의 출석 기록")
        content.addView(statusTitle)
        statusLabels = mutableMapOf()

        games.forEach { game ->
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(16), dp(14), dp(16), dp(14))
                setBackgroundColor(0xFFFFFFFF.toInt())
                elevation = dp(1).toFloat()
            }
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            row.addView(TextView(this).apply {
                text = game
                textSize = 17f
                setTextColor(0xFF252A33.toInt())
                typeface = android.graphics.Typeface.DEFAULT_BOLD
            }, LinearLayout.LayoutParams(0, -2, 1f))

            val status = TextView(this).apply {
                textSize = 13f
                setTextColor(0xFF68717D.toInt())
            }
            statusLabels[game] = status
            row.addView(status)
            card.addView(row)

            val buttons = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(12), 0, 0)
            }
            val checkButton = Button(this).apply {
                text = "출석 완료로 기록"
                isAllCaps = false
                setOnClickListener {
                    prefs.edit().putString(key(game), today()).apply()
                    updateStatuses()
                }
            }
            buttons.addView(checkButton, LinearLayout.LayoutParams(0, dp(46), 1f))
            val openButton = Button(this).apply {
                text = "HoYoLAB 열기"
                isAllCaps = false
                setOnClickListener { openHoyolab() }
            }
            buttons.addView(openButton, LinearLayout.LayoutParams(0, dp(46), 1f).apply {
                leftMargin = dp(8)
            })
            card.addView(buttons)
            val lp = LinearLayout.LayoutParams(-1, -2)
            lp.bottomMargin = dp(12)
            content.addView(card, lp)
        }

        content.addView(sectionTitle("매일 알림 설정"))
        val reminderCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(14))
            setBackgroundColor(0xFFFFFFFF.toInt())
            elevation = dp(1).toFloat()
        }
        reminderLabel = TextView(this).apply {
            textSize = 14f
            setTextColor(0xFF59616D.toInt())
        }
        reminderCard.addView(reminderLabel)
        val timeButton = Button(this).apply {
            text = "알림 시간 설정"
            isAllCaps = false
            setOnClickListener { showTimePicker() }
        }
        reminderCard.addView(timeButton)
        val disableButton = Button(this).apply {
            text = "알림 끄기"
            isAllCaps = false
            setOnClickListener {
                WorkManager.getInstance(this@MainActivity).cancelUniqueWork(WORK_NAME)
                prefs.edit().putBoolean("reminder_enabled", false).apply()
                updateReminderLabel()
                Toast.makeText(this@MainActivity, "매일 알림을 껐습니다.", Toast.LENGTH_SHORT).show()
            }
        }
        reminderCard.addView(disableButton)
        content.addView(reminderCard)

        content.addView(TextView(this).apply {
            text = "안내: 이 앱은 출석을 대신 제출하지 않습니다. HoYoLAB 공식 페이지를 열고 직접 출석한 뒤, 완료 기록을 눌러 저장하세요. 로그인 정보는 앱에 입력하거나 저장하지 않습니다."
            textSize = 12f
            setTextColor(0xFF7B838E.toInt())
            setPadding(0, dp(18), 0, dp(10))
        })

        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
        updateStatuses()
        updateReminderLabel()
    }

    private fun sectionTitle(text: String) = TextView(this).apply {
        this.text = text
        textSize = 17f
        typeface = android.graphics.Typeface.DEFAULT_BOLD
        setTextColor(0xFF303640.toInt())
        setPadding(0, dp(8), 0, dp(12))
    }

    private fun updateStatuses() {
        games.forEach { game ->
            val done = prefs.getString(key(game), "") == today()
            statusLabels[game]?.text = if (done) "오늘 완료 ✓" else "미기록"
            statusLabels[game]?.setTextColor(if (done) 0xFF16834A.toInt() else 0xFF8A929D.toInt())
        }
    }

    private fun updateReminderLabel() {
        val enabled = prefs.getBoolean("reminder_enabled", false)
        val hour = prefs.getInt("reminder_hour", 9)
        val minute = prefs.getInt("reminder_minute", 0)
        reminderLabel.text = if (enabled) {
            "매일 ${String.format(Locale.KOREA, "%02d:%02d", hour, minute)}에 출석 알림을 보냅니다."
        } else "현재 알림이 꺼져 있습니다."
    }

    private fun showTimePicker() {
        val hour = prefs.getInt("reminder_hour", 9)
        val minute = prefs.getInt("reminder_minute", 0)
        android.app.TimePickerDialog(this, { _, h, m ->
            prefs.edit().putInt("reminder_hour", h).putInt("reminder_minute", m)
                .putBoolean("reminder_enabled", true).apply()
            scheduleReminder(h, m)
            updateReminderLabel()
            Toast.makeText(this, "매일 알림 시간을 저장했습니다.", Toast.LENGTH_SHORT).show()
        }, hour, minute, true).show()
    }

    private fun scheduleReminder(hour: Int, minute: Int) {
        val now = Calendar.getInstance()
        val next = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            if (!after(now)) add(Calendar.DAY_OF_YEAR, 1)
        }
        val delay = (next.timeInMillis - System.currentTimeMillis()).coerceAtLeast(0)
        val request = PeriodicWorkRequestBuilder<ReminderWorker>(24, TimeUnit.HOURS)
            .setInitialDelay(delay, TimeUnit.MILLISECONDS)
            .build()
        WorkManager.getInstance(this).enqueueUniquePeriodicWork(
            WORK_NAME, ExistingPeriodicWorkPolicy.UPDATE, request
        )
    }

    private fun openHoyolab() {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.hoyolab.com/"))
        startActivity(intent)
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID, "일일 출석 알림", NotificationManager.IMPORTANCE_DEFAULT
            ).apply { description = "HoYoLAB 일일 출석을 잊지 않도록 알려드립니다." }
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 100)
        }
    }

    private fun key(game: String) = "checkin_$game"
    private fun today() = SimpleDateFormat("yyyy-MM-dd", Locale.KOREA).format(Date())
    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
}

class ReminderWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    override fun doWork(): Result {
        val prefs = applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (!prefs.getBoolean("reminder_enabled", false)) return Result.success()

        val manager = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val intent = applicationContext.packageManager.getLaunchIntentForPackage(applicationContext.packageName)
        val pending = PendingIntent.getActivity(
            applicationContext, 0, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = if (Build.VERSION.SDK_INT >= 26) {
            android.app.Notification.Builder(applicationContext, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle("HoYoLAB 출석 확인")
                .setContentText("오늘의 게임 출석을 확인해 보세요.")
                .setContentIntent(pending)
                .setAutoCancel(true)
                .build()
        } else {
            @Suppress("DEPRECATION")
            android.app.Notification.Builder(applicationContext)
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle("HoYoLAB 출석 확인")
                .setContentText("오늘의 게임 출석을 확인해 보세요.")
                .setContentIntent(pending)
                .setAutoCancel(true)
                .build()
        }
        manager.notify(2001, notification)
        return Result.success()
    }
}
