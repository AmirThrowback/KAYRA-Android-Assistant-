package com.kayra.assistant.tools

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.telephony.SmsManager
import com.kayra.assistant.service.KayraAccessibilityService
import com.kayra.assistant.service.KayraCallScreeningService
import com.kayra.assistant.service.KayraNotificationListener
import org.json.JSONArray
import org.json.JSONObject

class KayraToolRegistry(private val context: Context) {

    fun getToolDeclarationsJson(): JSONArray {
        val declarations = JSONArray()

        declarations.put(JSONObject().apply {
            put("name", "open_app")
            put("description", "Launch an Android app by common name such as whatsapp, youtube, spotify, chrome, camera, or settings.")
            put("parameters", JSONObject().apply {
                put("type", "OBJECT")
                put("properties", JSONObject().apply {
                    put("app_name", JSONObject().apply {
                        put("type", "STRING")
                        put("description", "Name of the app to open")
                    })
                })
                put("required", JSONArray().put("app_name"))
            })
        })

        declarations.put(JSONObject().apply {
            put("name", "toggle_busy_call_guard")
            put("description", "Enable or disable KAYRA automatic call screening that declines incoming calls and sends an auto-reply message.")
            put("parameters", JSONObject().apply {
                put("type", "OBJECT")
                put("properties", JSONObject().apply {
                    put("enabled", JSONObject().apply { put("type", "BOOLEAN") })
                    put("reply_message", JSONObject().apply { put("type", "STRING") })
                })
                put("required", JSONArray().put("enabled"))
            })
        })

        declarations.put(JSONObject().apply {
            put("name", "reply_latest_notification")
            put("description", "Reply silently to the latest incoming WhatsApp, Instagram, or SMS notification using Android RemoteInput.")
            put("parameters", JSONObject().apply {
                put("type", "OBJECT")
                put("properties", JSONObject().apply {
                    put("sender_hint", JSONObject().apply { put("type", "STRING") })
                    put("message", JSONObject().apply { put("type", "STRING") })
                })
                put("required", JSONArray().put("message"))
            })
        })

        declarations.put(JSONObject().apply {
            put("name", "send_sms")
            put("description", "Send a direct SMS text message to a phone number.")
            put("parameters", JSONObject().apply {
                put("type", "OBJECT")
                put("properties", JSONObject().apply {
                    put("phone_number", JSONObject().apply { put("type", "STRING") })
                    put("message", JSONObject().apply { put("type", "STRING") })
                })
                put("required", JSONArray().put("phone_number").put("message"))
            })
        })

        declarations.put(JSONObject().apply {
            put("name", "tap_screen_element")
            put("description", "Find and click a visible button or text label on the current phone screen via AccessibilityService.")
            put("parameters", JSONObject().apply {
                put("type", "OBJECT")
                put("properties", JSONObject().apply {
                    put("label", JSONObject().apply { put("type", "STRING") })
                })
                put("required", JSONArray().put("label"))
            })
        })

        return JSONArray().put(JSONObject().put("functionDeclarations", declarations))
    }

    fun executeTool(name: String, args: JSONObject): JSONObject {
        return try {
            when (name) {
                "open_app" -> openApp(args.optString("app_name"))
                "toggle_busy_call_guard" -> {
                    val enabled = args.optBoolean("enabled", true)
                    val msg = args.optString("reply_message", "Hey, I'm currently busy. KAYRA will follow up shortly.")
                    KayraCallScreeningService.isBusyModeEnabled = enabled
                    KayraCallScreeningService.autoReplyMessage = msg
                    JSONObject().put("status", "ok").put("busy_guard_enabled", enabled).put("reply_message", msg)
                }
                "reply_latest_notification" -> {
                    val hint = args.optString("sender_hint", "")
                    val message = args.optString("message")
                    val sent = KayraNotificationListener.replyToLatest(hint, message)
                    JSONObject().put("status", if (sent) "sent" else "no_active_replyable_notification")
                }
                "send_sms" -> {
                    val phone = args.optString("phone_number")
                    val msg = args.optString("message")
                    @Suppress("DEPRECATION")
                    SmsManager.getDefault().sendTextMessage(phone, null, msg, null, null)
                    JSONObject().put("status", "sms_sent").put("to", phone)
                }
                "tap_screen_element" -> {
                    val label = args.optString("label")
                    val clicked = KayraAccessibilityService.instance?.clickNodeByText(label) ?: false
                    JSONObject().put("status", if (clicked) "clicked" else "element_not_found").put("label", label)
                }
                else -> JSONObject().put("error", "Unknown tool: $name")
            }
        } catch (e: Exception) {
            JSONObject().put("error", e.message ?: "Tool execution failed")
        }
    }

    private fun openApp(rawName: String): JSONObject {
        val normalized = rawName.trim().lowercase()
        val pkg = when {
            "whatsapp" in normalized -> "com.whatsapp"
            "youtube" in normalized -> "com.google.android.youtube"
            "instagram" in normalized -> "com.instagram.android"
            "facebook" in normalized -> "com.facebook.katana"
            "spotify" in normalized -> "com.spotify.music"
            "chrome" in normalized -> "com.android.chrome"
            "settings" in normalized -> {
                val intent = Intent(android.provider.Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(intent)
                return JSONObject().put("status", "opened_settings")
            }
            "camera" in normalized -> {
                val intent = Intent(android.provider.MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(intent)
                return JSONObject().put("status", "opened_camera")
            }
            else -> null
        }

        if (pkg != null) {
            val launchIntent = context.packageManager.getLaunchIntentForPackage(pkg)
            if (launchIntent != null) {
                launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(launchIntent)
                return JSONObject().put("status", "launched").put("package", pkg)
            }
        }

        val webIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=${Uri.encode(rawName)}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(webIntent)
        return JSONObject().put("status", "opened_web_fallback").put("query", rawName)
    }
}
