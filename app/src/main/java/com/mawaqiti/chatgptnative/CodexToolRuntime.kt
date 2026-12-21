package com.mawaqiti.chatgptnative

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import org.json.JSONArray
import org.json.JSONObject

/** Android and integrated Termux tools. Termux commands run as the normal app user, never as root. */
internal object CodexToolRuntime {
    fun definitions() = JSONArray().apply {
        put(fn("get_device_info", "Get Android device information.", empty()))
        put(fn("get_current_time", "Get local date and time.", empty()))
        put(fn("list_launcher_apps", "List launchable Android apps.", empty()))
        put(fn("open_url", "Open an HTTPS URL after user confirmation.", obj("url" to str("HTTPS URL"), req = listOf("url"))))
        put(fn("open_app", "Open an installed app after user confirmation.", obj("package_name" to str("Package name"), req = listOf("package_name"))))
        put(fn("termux_get_environment", "Inspect Termux OS, architecture, paths, shell and installed developer tools.", empty()))
        put(fn("termux_run_command", "Run shell commands, scripts, package operations, builds and tests in integrated Termux as the normal app user. Destructive, privilege-escalating, credential-access and outbound-transfer commands require confirmation.", obj(
            "command" to str("Shell command or script"),
            "cwd" to str("Optional working directory"),
            "timeout_seconds" to JSONObject().put("type", "integer").put("minimum", 1).put("maximum", 180),
            req = listOf("command"))))
        put(fn("termux_list_directory", "List files in Termux home or shared storage.", obj("path" to str("Directory path; defaults to Termux home"))))
        put(fn("termux_read_file", "Read UTF-8 text files in Termux home or shared storage; credential-like files require confirmation.", obj("path" to str("File path"), req = listOf("path"))))
        put(fn("termux_installed_packages", "List installed Termux packages.", empty()))
        put(fn("termux_search_packages", "Search available Termux packages.", obj("query" to str("Package search phrase"), req = listOf("query"))))
    }

    private fun empty() = JSONObject().put("type", "object").put("properties", JSONObject()).put("required", JSONArray())
    private fun str(desc: String) = JSONObject().put("type", "string").put("description", desc)
    private fun obj(vararg p: Pair<String, JSONObject>, req: List<String> = emptyList()): JSONObject {
        val props = JSONObject(); p.forEach { props.put(it.first, it.second) }
        return JSONObject().put("type", "object").put("properties", props).put("required", JSONArray(req))
    }
    private fun fn(n: String, d: String, p: JSONObject) = JSONObject()
        .put("type", "function").put("name", n).put("description", d).put("parameters", p).put("strict", false)

    fun execute(activity: Activity, name: String, args: JSONObject, approve: (String) -> Boolean): String {\n        return try {
        when (name) {
            "get_device_info" -> JSONObject().put("manufacturer", Build.MANUFACTURER).put("model", Build.MODEL)
                .put("android_release", Build.VERSION.RELEASE).put("sdk", Build.VERSION.SDK_INT).put("app_package", activity.packageName).toString()
            "get_current_time" -> JSONObject().put("iso8601", java.time.OffsetDateTime.now().toString())
                .put("timezone", java.util.TimeZone.getDefault().id).toString()
            "list_launcher_apps" -> {
                val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                val apps = JSONArray()
                activity.packageManager.queryIntentActivities(intent, 0).distinctBy { it.activityInfo.packageName }.take(150).forEach {
                    apps.put(JSONObject().put("label", it.loadLabel(activity.packageManager).toString()).put("package_name", it.activityInfo.packageName))
                }
                JSONObject().put("apps", apps).put("count", apps.length()).toString()
            }
            "open_url" -> {
                val value = args.optString("url").trim(); val uri = Uri.parse(value)
                if (uri.scheme != "https" || uri.host.isNullOrBlank()) return error("Only valid HTTPS URLs are allowed.")
                if (!approve("السماح بفتح الرابط؟\\n$value")) return error("User declined the action.")
                activity.startActivity(Intent(Intent.ACTION_VIEW, uri)); JSONObject().put("opened", true).put("url", value).toString()
            }
            "open_app" -> {
                val pkg = args.optString("package_name").trim()
                if (!pkg.matches(Regex("[A-Za-z0-9_]+(\\\\.[A-Za-z0-9_]+)+"))) return error("Invalid package name.")
                val launch = activity.packageManager.getLaunchIntentForPackage(pkg) ?: return error("No launchable app found.")
                if (!approve("السماح بفتح التطبيق؟\\n$pkg")) return error("User declined the action.")
                activity.startActivity(launch); JSONObject().put("opened", true).put("package_name", pkg).toString()
            }
            "termux_get_environment" -> runTermux(activity,
                "printf 'HOME=%s\\nPREFIX=%s\\nPATH=%s\\n' \\$HOME \\$PREFIX \\$PATH; uname -a; termux-info 2>&1 | head -n 100; for x in bash apt pkg python python3 git node npm clang make cmake ruby perl; do command -v \\$x 2>/dev/null || true; done",
                null, 90, "فحص بيئة Termux")
            "termux_run_command" -> {
                val command = args.optString("command").trim()
                val cwd = args.optString("cwd").trim().takeIf { it.isNotBlank() }
                val timeout = args.optInt("timeout_seconds", 90).coerceIn(1, 180)
                if (risky(command) && !approve("الأمر قد يكون مدمراً أو يصل إلى بيانات حساسة أو ينقل بيانات إلى الخارج. هل تسمح؟\\n\\n@@{command.take(1600)}")) {
                    error("User declined the command.")
                } else runTermux(activity, command, cwd, timeout, "تنفيذ أمر Termux")
            }
            "termux_list_directory" -> {
                val path = args.optString("path").trim().ifBlank { "/data/data/com.termux/files/home" }
                if (!workspacePath(path)) return error("المسار خارج Termux home أو shared storage.")
                runTermux(activity, "ls -la -- @@{quote(path)}", null, 30, "عرض مجلد Termux")
            }
            "termux_read_file" -> {
                val path = args.optString("path").trim()
                if (!workspacePath(path)) return error("قراءة الملفات متاحة داخل Termux home أو shared storage فقط.")
                if (sensitive(path) && !approve("الملف قد يحتوي مفاتيح أو بيانات دخول. هل تسمح بقراءته؟\\n$path")) error("User declined sensitive file access.")
                else runTermux(activity, "cat -- @@{quote(path)}", null, 45, "قراءة ملف Termux")
            }
            "termux_installed_packages" -> runTermux(activity, "dpkg-query -W 2>/dev/null | head -n 300", null, 45, "قائمة حزم Termux")
            "termux_search_packages" -> {
                val q = args.optString("query").trim()
                if (q.isBlank()) return error("Search query is required.")
                runTermux(activity, "apt-cache search -- @@{quote(q)} | head -n 100", null, 60, "البحث عن حزم Termux")
            }
            else -> error("Tool not available: $name")
        }
    } catch (e: Exception) { error(e.message ?: e.javaClass.simpleName) }

    private fun runTermux(a: Activity, command: String, cwd: String?, timeout: Int, label: String): String {
        val r = TermuxAgentBridge.run(a, command, cwd, timeout); r.put("command_label", label); return r.toString()
    }
    private fun workspacePath(path: String): Boolean {
        val p = path.trim()
        return p == "$" + "HOME" || p.startsWith("$" + "HOME/") ||
            p == "/data/data/com.termux/files/home" || p.startsWith("/data/data/com.termux/files/home/") ||
            p == "/storage/emulated/0" || p.startsWith("/storage/emulated/0/") || p == "/sdcard" || p.startsWith("/sdcard/")
    }
    private fun sensitive(path: String) = listOf(".ssh", ".gnupg", ".termux", ".env", "credential", "secret", "token", "keystore", "password", "id_rsa", "id_ed25519").any { path.lowercase().contains(it) }
    private fun risky(command: String): Boolean {
        val c = command.lowercase()
        return listOf(
            Regex("""(^|[;&|\\s])(rm|rmdir|shred|wipefs|mkfs|fdisk|parted|dd)([;&|\\s]|$)"""),
            Regex("""(^|[;&|\\s])(su|sudo|reboot|shutdown|poweroff)([;&|\\s]|$)"""),
            Regex("""chmod\\s+(-r\\s+)?777|chown\\s+-r"""),
            Regex("""(curl|wget|nc|netcat|scp|sftp|ssh)\\s"""),
            Regex("""(/\\.ssh/|/\\.gnupg/|\\.env|id_rsa|id_ed25519|credentials|password|secret|token)"""),
            Regex("""(>\\s*/data/data/|>\\s*/system/|>\\s*/vendor/)""")
        ).any { it.containsMatchIn(c) }
    }
    private fun quote(s: String) = "'" + s.replace("'", "'\\''") + "'"
    private fun error(message: String) = JSONObject().put("ok", false).put("error", message).toString()
}
