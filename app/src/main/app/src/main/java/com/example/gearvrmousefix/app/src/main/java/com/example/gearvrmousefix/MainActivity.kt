package com.example.gearvrmousefix

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import kotlin.concurrent.thread

class MainActivity : AppCompatActivity() {

    private val ACTION_USB_PERMISSION = "com.example.gearvrmousefix.USB_PERMISSION"
    private lateinit var usbManager: UsbManager
    private lateinit var statusText: TextView

    private val VID = 0x04E8
    private val PID = 0xA500
    private val sensitivity = 2.0f

    @Volatile private var running = false

    private val usbReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == ACTION_USB_PERMISSION) {
                val device = if (Build.VERSION.SDK_INT >= 33) {
                    intent.getParcelableExtra(UsbManager.EXTRA_DEVICE, UsbDevice::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(UsbManager.EXTRA_DEVICE)
                }
                if (intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false) && device != null) {
                    startReading(device)
                } else {
                    statusText.text = "USB permission denied."
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        usbManager = getSystemService(USB_SERVICE) as UsbManager

        statusText = TextView(this).apply {
            text = "Status: Ready"
            textSize = 18f
            setPadding(40, 80, 40, 40)
        }

        val a11yBtn = Button(this).apply {
            text = "1. Enable Accessibility Service"
            setOnClickListener {
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
        }

        val connectBtn = Button(this).apply {
            text = "2. Connect Gear VR & Fix Click"
            setOnClickListener { findAndRequestGearVR() }
        }

        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(statusText)
            addView(a11yBtn)
            addView(connectBtn)
        })

        val filter = IntentFilter(ACTION_USB_PERMISSION)
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(usbReceiver, filter, RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(usbReceiver, filter)
        }

        findAndRequestGearVR()
    }

    private fun findAndRequestGearVR() {
        val device = usbManager.deviceList.values.firstOrNull {
            it.vendorId == VID && it.productId == PID
        }
        if (device == null) {
            statusText.text = "Gear VR (04E8:A500) not found. Plug it in."
            return
        }
        if (usbManager.hasPermission(device)) {
            startReading(device)
        } else {
            val flags = if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
            val pi = PendingIntent.getBroadcast(this, 0, Intent(ACTION_USB_PERMISSION), flags)
            usbManager.requestPermission(device, pi)
        }
    }

    private fun startReading(device: UsbDevice) {
        if (running) return
        val intf = (0 until device.interfaceCount)
            .map { device.getInterface(it) }
            .firstOrNull { it.id == 1 } ?: return

        val endpoint = (0 until intf.endpointCount)
            .map { intf.getEndpoint(it) }
            .firstOrNull { it.direction == UsbConstants.USB_DIR_IN } ?: return

        val conn = usbManager.openDevice(device) ?: run {
            statusText.text = "Failed to open USB device."
            return
        }

        if (!conn.claimInterface(intf, true)) {
            statusText.text = "Failed to claim interface 1."
            conn.close()
            return
        }

        running = true
        statusText.text = "Connected! Ignoring stuck left-click."

        thread(isDaemon = true) {
            val buffer = ByteArray(endpoint.maxPacketSize.coerceAtLeast(8))
            var lastTapTime = 0L
            var movedSinceTouch = false

            while (running) {
                val n = conn.bulkTransfer(endpoint, buffer, buffer.size, 100)
                if (n >= 3) {
                    val buttons = buffer[0].toInt() and 0xFF
                    val dx = buffer[1].toInt()
                    val dy = buffer[2].toInt()

                    if (dx != 0 || dy != 0) {
                        movedSinceTouch = true
                        CursorAccessibilityService.instance?.moveBy(dx * sensitivity, dy * sensitivity)
                    } else if (movedSinceTouch && System.currentTimeMillis() - lastTapTime > 300) {
                        movedSinceTouch = false
                    }

                    if ((buttons and 0x02) != 0) {
                        val now = System.currentTimeMillis()
                        if (now - lastTapTime > 400) {
                            CursorAccessibilityService.instance?.pressBack()
                            lastTapTime = now
                        }
                    }
                }
            }
            conn.releaseInterface(intf)
            conn.close()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        running = false
        unregisterReceiver(usbReceiver)
    }
}
