package com.mawaqiti.chatgptnative

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/**
 * Small, explicitly-scoped on-device tools. No shell, arbitrary file access,
 * hidden data collection, or background app control is exposed to the model.
 */
internal object CodexToolRuntime {
    fun definitions(): JSONArray = JSONArray().apply {
        put(function("get_device_info", "Get basic Android device and app runtime information.", JSONObject().put("type", "object").put("properties", JSONObject()).put("required", JSONArray())))
        put(function("get_current_time", "Get the device's current local date and time.", JSONObject().put("type", "object").put("properties", JSONObject()).put("required", JSONArray())))
        put(function("list_launcher_apps", "List launchable apps visible to this Android app.", JSONObject().put("type", "object").put("properties", JSONObject()).put("required", JSONArray())))
        put(function("open_url", "Ask the user before opening an HTTPS website in the browser.", JSONObject().put("type", "object").put("properties", JSONObject().put("url", JSONObject().put("type", "string").put("description", "An https URL"))).put("required", JSONArray().put("url"))))
        put(function("open_app", "Ask the user before opening an installed app by its package name.", JSONObject().put("type", "object").put("properties", JSONObject().put("package_name", JSONObject().put("type", "string"))).put("required", JSONArray().put("package_name"))))
    }

    private fun function(name: String, description: String, schema: JSONObject) =
        JSONObject().put("type", "function").put("name", name).put("description", description).put("parameters", schema).put("strict", false)

    fun execute(activity: Activity, name: String, args: JSONObject, approve: (String) -> Boolean): String {
        return when (name) {
            "get_device_info" -> JSONObject()
                .put("manufacturer", Build.MANUFACTURER)
                .put("model", Build.MODEL)
                .put("android_release", Build.VERSION.RELEASE)
                .put("sdk", Build.VERSION.SDK_INT)
                .put("app_package", activity.packageName).toString()
            "get_current_time" -> JSONObject()
                .put("iso8601", java.time.OffsetDateTime.now().toString())
                .put("timezone", java.util.TimeZone.getDefault().id).toString()
            "list_launcher_apps" -> {
                val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                val resolved = activity.packageManager.queryIntentActivities(intent, 0)
                val list = JSONArray()
                resolved.distinctBy { it.activityInfo.packageName }.take(150).forEach {
                    list.put(JSONObject().put("label", it.loadLabel(activity.packageManager).toString())
                        .put("package_name", it.activityInfo.packageName))
                }
                JSONObject().put("apps", list).put("count", list.length()).toString()
            }
            "open_url" -> {
                val value = args.optString("url").trim()
                val uri = Uri.parse(value)
                if (uri.scheme != "https" || uri.host.isNullOrBlank()) return error("Only valid HTTPS URLs are allowed.")
                if (!approve("السماح بفتح هذا الرابط في المتصفح؟\\n$value")) return error("User declined the action.")
                activity.startActivity(Intent(Intent.ACTION_VIEW, uri))
                JSONObject().put("opened", true).put("url", value).toString()
            }
            "open_app" -> {
                val pkg = args.optString("package_name").trim()
                if (!pkg.matches(Regex("[A-Za-z0-9_]+(\\.[A-Za-z0-9_]+)+"))) return error("Invalid package name.")
                val launch = activity.packageManager.getLaunchIntentForPackage(pkg) ?: return error("No launchable app found for this package.")
                if (!approve("السماح بفتح التطبيق؟\\n$pkg")) return error("User declined the action.")
                activity.startActivity(launch)
                JSONObject().put("opened", true).put("package_name", pkg).toString()
            }
            else -> error("Tool not available: $name")
        }
    }

    private fun error(message: String) = JSONObject().put("error", message).toString()
}
