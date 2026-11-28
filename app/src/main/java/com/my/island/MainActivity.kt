package com.my.island

import android.Manifest
import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import kotlin.concurrent.thread

class MainActivity : Activity() {

    private lateinit var status: TextView
    private lateinit var listBox: LinearLayout
    private var apps: List<AppRow> = emptyList()

    private data class AppRow(val pkg: String, val label: String, val icon: Drawable?)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val d = resources.displayMetrics.density
        val pad = (20 * d).toInt()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad)
        }
        root.addView(TextView(this).apply {
            text = "Pixel Island"
            textSize = 26f
            setTextColor(Color.BLACK)
        })
        status = TextView(this).apply { textSize = 15f; setPadding(0, pad / 2, 0, pad / 2) }
        root.addView(status)

        fun button(label: String, action: () -> Unit) = root.addView(
            Button(this).apply { text = label; isAllCaps = false; setOnClickListener { action() } },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )

        button("① 알림 접근 허용") {
            try {
                startActivity(
                    Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS).putExtra(
                        Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME,
                        ComponentName(this, NotiListener::class.java).flattenToString()
                    )
                )
            } catch (_: Exception) {
                startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            }
        }
        button("② 다른 앱 위에 표시 허용") {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
        }

        root.addView(Switch(this).apply {
            text = "섬에 알림 표시"
            textSize = 16f
            isChecked = Prefs.enabled(this@MainActivity)
            setPadding(0, pad / 2, 0, pad / 2)
            setOnCheckedChangeListener { _, on -> Prefs.setEnabled(this@MainActivity, on) }
        })

        button("테스트 알림 보내기 (3초 뒤, 홈으로 나가서 확인)") {
            if (Build.VERSION.SDK_INT >= 33 &&
                checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) {
                requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
            } else {
                status.postDelayed({ postTestNotification() }, 3000)
            }
        }

        root.addView(TextView(this).apply {
            text = "알림 받을 앱"
            textSize = 18f
            setTextColor(Color.BLACK)
            setPadding(0, pad, 0, pad / 4)
        })
        val search = EditText(this).apply { hint = "앱 이름 검색"; setSingleLine() }
        root.addView(search)
        listBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(listBox)
        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) = renderList(s?.toString().orEmpty())
        })

        val scroll = ScrollView(this).apply { addView(root) }
        scroll.setOnApplyWindowInsetsListener { v, insets ->
            v.setPadding(0, insets.getInsets(WindowInsets.Type.systemBars()).top, 0, 0)
            insets
        }
        setContentView(scroll)
        window.insetsController?.setSystemBarsAppearance(
            android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS,
            android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
        )

        listBox.addView(TextView(this).apply { text = "앱 목록 불러오는 중…" })
        thread {
            val pm = packageManager
            val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val rows = pm.queryIntentActivities(launcher, 0)
                .map { it.activityInfo.packageName }
                .distinct()
                .filter { it != packageName }
                .mapNotNull { pkg ->
                    try {
                        val ai = pm.getApplicationInfo(pkg, 0)
                        AppRow(pkg, pm.getApplicationLabel(ai).toString(), pm.getApplicationIcon(ai))
                    } catch (_: Exception) { null }
                }
            runOnUiThread {
                val sel = Prefs.selected(this)
                // 선택한 앱을 위로, 나머지는 이름순
                apps = rows.sortedWith(compareBy<AppRow>({ it.pkg !in sel }, { it.label.lowercase() }))
                renderList(search.text.toString())
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun refresh() {
        val listener = NotiListener.isGranted(this)
        val overlay = Settings.canDrawOverlays(this)
        fun mark(b: Boolean) = if (b) "✅" else "❌"
        status.text = "${mark(listener)} 알림 접근\n${mark(overlay)} 다른 앱 위에 표시\n" +
            "선택한 앱 ${Prefs.selected(this).size}개"
    }

    private fun renderList(query: String) {
        listBox.removeAllViews()
        val d = resources.displayMetrics.density
        val sel = Prefs.selected(this)
        apps.filter { query.isBlank() || it.label.contains(query, ignoreCase = true) }.forEach { app ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, (6 * d).toInt(), 0, (6 * d).toInt())
            }
            row.addView(
                ImageView(this).apply { setImageDrawable(app.icon) },
                LinearLayout.LayoutParams((36 * d).toInt(), (36 * d).toInt())
            )
            val cb = CheckBox(this).apply {
                text = app.label
                textSize = 15f
                isChecked = app.pkg in sel
                setPadding((8 * d).toInt(), 0, 0, 0)
                setOnCheckedChangeListener { _, on ->
                    Prefs.setSelected(this@MainActivity, app.pkg, on)
                    refresh()
                }
            }
            row.addView(cb, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            listBox.addView(row)
        }
    }

    private fun postTestNotification() {
        val nm = getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel("test") == null) {
            nm.createNotificationChannel(NotificationChannel("test", "테스트", NotificationManager.IMPORTANCE_DEFAULT))
        }
        nm.notify(
            1,
            Notification.Builder(this, "test")
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle("Pixel Island")
                .setContentText("섬에 알림이 잘 떠요 👋")
                .setAutoCancel(true)
                .build()
        )
    }
}
