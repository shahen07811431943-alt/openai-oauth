package com.mawaqiti.chatgptnative

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import org.json.JSONArray
import org.json.JSONObject
import java.net.URL
import java.util.UUID
import javax.net.ssl.HttpsURLConnection

/** Android and integrated Termux tools. Termux commands run as the normal app user, never as root. */
internal object CodexToolRuntime {
    fun definitions() = JSONArray().apply {
        put(fn("get_device_info", "Get Android device information.", empty()))
        put(fn("get_current_time", "Get local date and time.", empty()))
        put(fn("list_launcher_apps", "List launchable Android apps.", empty()))
        put(fn("open_url", "Open an HTTPS URL after user confirmation.", obj("url" to str("HTTPS URL"), req = listOf("url"))))
        put(fn("web_fetch", "Fetch a public HTTPS web page or text resource with GET only. No credentials are sent. Returns bounded text.", obj("url" to str("HTTPS URL"), req = listOf("url"))))
        put(fn("open_app", "Open an installed app after user confirmation.", obj("package_name" to str("Package name"), req = listOf("package_name"))))
        put(fn("termux_get_environment", "Inspect Termux OS, architecture, paths, shell and installed developer tools.", empty()))
        put(fn("termux_self_test", "Run a real end-to-end diagnostic through the embedded Termux service and verify stdout, exit code, shell and storage access.", empty()))
        put(fn("termux_workspace_summary", "Summarize workspace folders, disk space, Git repositories and installed developer toolchain.", empty()))
        put(fn("termux_list_jobs", "List persistent background jobs, their state, exit codes and latest log lines, including after app restart.", empty()))
        put(fn("termux_recover_jobs", "Reconcile saved task records with Termux job directories after app restart and update durable states.", empty()))
        put(fn("termux_list_saved_tasks", "Read durable local task history and current statuses saved in SQLite.", empty()))
        put(fn("agent_memory_save", "Save a non-secret project decision, architecture note, constraint or progress fact for future sessions.", obj("project_key" to str("Stable project identifier or path"), "title" to str("Short memory title"), "content" to str("Useful non-secret memory content"), "tags" to str("Optional comma-separated search tags"), req = listOf("project_key", "title", "content"))))
        put(fn("agent_memory_search", "Search durable project memories before asking the user to repeat known project context.", obj("query" to str("Search terms"), "project_key" to str("Optional project identifier filter"))))
        put(fn("agent_skill_save", "Save a reusable, human-readable workflow skill. This stores instructions only; it never executes downloaded code automatically.", obj("name" to str("Unique skill name"), "description" to str("When this skill should be used"), "instructions" to str("Reusable step-by-step instructions and validation criteria"), "tags" to str("Optional comma-separated tags"), req = listOf("name", "description", "instructions"))))
        put(fn("agent_skill_list", "Find reusable workflow skills and retrieve their instructions.", obj("query" to str("Optional name, description or tag filter"))))
        put(fn("agent_artifact_register", "Register an existing file in the durable artifact library.", obj("path" to str("Absolute file path inside Termux home or shared storage"), "project_key" to str("Optional project identifier"), "task_id" to str("Optional task ID"), req = listOf("path"))))
        put(fn("agent_artifact_search", "Search registered outputs by name, path, MIME type or task ID.", obj("query" to str("Optional search phrase"), "project_key" to str("Optional project filter"))))
        put(fn("agent_artifact_preview", "Read a bounded text preview of a registered text or source-code artifact.", obj("artifact_id" to str("Artifact ID returned by search"), req = listOf("artifact_id"))))
        put(fn("agent_artifact_open", "Open a registered image, PDF, video, or other file in an installed Android viewer through Termux. Ask for user approval before opening.", obj("artifact_id" to str("Artifact ID returned by search"), req = listOf("artifact_id"))))
        put(fn("termux_list_workspaces", "List project workspaces previously remembered by the agent.", empty()))
        put(fn("termux_remember_workspace", "Persist a project path, label and non-secret notes for future sessions.", obj("path" to str("Project directory"), "label" to str("Project name"), "notes" to str("Non-secret project notes"), req = listOf("path", "label"))))
        put(fn("termux_write_file", "Create or atomically replace a UTF-8 text file inside the approved workspace.", obj("path" to str("Destination file path"), "content" to str("Complete UTF-8 file contents"), req = listOf("path", "content"))))
        put(fn("termux_delete_path", "Delete a file or directory inside the approved workspace after explicit confirmation. Workspace roots cannot be deleted.", obj("path" to str("File or directory to delete"), req = listOf("path"))))
        put(fn("termux_run_command", "Run shell commands, scripts, package operations, builds and tests in integrated Termux as the normal app user. Destructive, privilege-escalating, credential-access and outbound-transfer commands require confirmation.", obj(
            "command" to str("Shell command or script"),
            "cwd" to str("Optional working directory"),
            "timeout_seconds" to JSONObject().put("type", "integer").put("minimum", 1).put("maximum", 180),
            req = listOf("command"))))
        put(fn("termux_start_job", "Start a long-running Termux command without blocking chat. Poll termux_get_job_status until completed and inspect exit_code and output.", obj("command" to str("Shell command or script"), "cwd" to str("Optional working directory"), req = listOf("command"))))
        put(fn("termux_get_job_status", "Check whether a Termux job is running or completed and retrieve its exit code and latest output. Poll while state is running; success requires exit_code zero.", obj("job_id" to str("Job ID returned by termux_start_job"), "wait_seconds" to JSONObject().put("type", "integer").put("minimum", 1).put("maximum", 10), req = listOf("job_id"))))
        put(fn("termux_stop_job", "Stop a running Termux job after explicit user confirmation.", obj("job_id" to str("Job ID returned by termux_start_job"), req = listOf("job_id"))))
        put(fn("termux_list_directory", "List files in Termux home or shared storage.", obj("path" to str("Directory path; defaults to Termux home"))))
        put(fn("termux_read_file", "Read UTF-8 text files in Termux home or shared storage; credential-like files require confirmation.", obj("path" to str("File path"), req = listOf("path"))))
        put(fn("termux_installed_packages", "List installed Termux packages.", empty()))
        put(fn("termux_search_packages", "Search available Termux packages.", obj("query" to str("Package search phrase"), req = listOf("query"))))
        put(fn("termux_install_package", "Install a Termux package from the official pkg repositories: any language runtime, compiler, library or tool. Requires user approval.", obj("package" to str("Termux package name, e.g. python, nodejs, golang, rust, clang"), req = listOf("package"))))
        put(fn("termux_create_tool", "Create a reusable tool in the agent's own tool factory under Termux home. Saves the source and run command, then runs the test. A tool can run only after its test passes.", obj(
            "name" to str("Tool name: lowercase letters, digits, _ or -, starting with a letter"),
            "description" to str("What the tool does and when to use it"),
            "entry" to str("Source file name, e.g. main.py"),
            "source" to str("Complete source code of the entry file"),
            "run_command" to str("Shell command that runs the tool, e.g. python3 main.py. Arguments arrive in the TOOL_ARGS environment variable as JSON"),
            "test_command" to str("Shell command that verifies the tool; must exit with status zero"),
            req = listOf("name", "description", "entry", "source", "run_command", "test_command"))))
        put(fn("termux_list_tools", "List tools built by the agent in its tool factory, with descriptions and run commands.", empty()))
        put(fn("termux_run_tool", "Run a tested tool from the tool factory. Arguments are passed in the TOOL_ARGS environment variable as a JSON string.", obj("name" to str("Tool name"), "arguments" to str("Optional JSON string of arguments"), req = listOf("name"))))
    }

    private fun empty() = JSONObject().put("type", "object").put("properties", JSONObject()).put("required", JSONArray())
    private fun str(desc: String) = JSONObject().put("type", "string").put("description", desc)
    private fun obj(vararg p: Pair<String, JSONObject>, req: List<String> = emptyList()): JSONObject {
        val props = JSONObject(); p.forEach { props.put(it.first, it.second) }
        return JSONObject().put("type", "object").put("properties", props).put("required", JSONArray(req))
    }
    private fun fn(n: String, d: String, p: JSONObject) = JSONObject()
        .put("type", "function").put("name", n).put("description", d).put("parameters", p).put("strict", false)

    fun execute(activity: Activity, name: String, args: JSONObject, approve: (String) -> Boolean): String {
        return try {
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
                if (!approve("السماح بفتح الرابط؟\n$value")) return error("User declined the action.")
                activity.startActivity(Intent(Intent.ACTION_VIEW, uri)); JSONObject().put("opened", true).put("url", value).toString()
            }
            "web_fetch" -> webFetch(args)
            "open_app" -> {
                val pkg = args.optString("package_name").trim()
                if (!pkg.matches(Regex("[A-Za-z0-9_]+(\\.[A-Za-z0-9_]+)+"))) return error("Invalid package name.")
                val launch = activity.packageManager.getLaunchIntentForPackage(pkg) ?: return error("No launchable app found.")
                if (!approve("السماح بفتح التطبيق؟\n$pkg")) return error("User declined the action.")
                activity.startActivity(launch); JSONObject().put("opened", true).put("package_name", pkg).toString()
            }
            "termux_get_environment" -> runTermux(activity,
                "printf 'HOME=%s\\nPREFIX=%s\\nPATH=%s\\n' \$HOME \$PREFIX \$PATH; uname -a; termux-info 2>&1 | head -n 100; for x in bash apt pkg python python3 git node npm clang make cmake ruby perl java javac gradle adb gh jq curl wget; do command -v \$x 2>/dev/null || true; done",
                null, 90, "فحص بيئة Termux")
            "termux_self_test" -> runTermux(activity,
                "set -eu; printf 'CHATGPT_TERMUX_BRIDGE_OK\\n'; printf 'HOME=%s\\n' \$HOME; printf 'PREFIX=%s\\n' \$PREFIX; printf 'PWD=%s\\n' \$(pwd -P); printf 'UID='; id; printf 'BASH='; bash --version | head -n 1; printf 'STORAGE='; if [ -d /storage/emulated/0 ]; then echo available; else echo unavailable; fi; printf 'EXIT_CHECK=PASS\\n'",
                null, 30, "اختبار اتصال Termux الحقيقي")
            "termux_workspace_summary" -> runTermux(activity,
                "printf '%s\\n' '--- OS ---'; uname -a; printf '%s\\n' '--- STORAGE ---'; df -h \$HOME /storage/emulated/0 2>&1 | head -n 10; printf '%s\\n' '--- HOME DIRECTORIES ---'; find \$HOME -mindepth 1 -maxdepth 1 -type d -print 2>/dev/null | head -n 80; printf '%s\\n' '--- GIT REPOSITORIES ---'; find \$HOME -mindepth 2 -maxdepth 5 -type d -name .git -print 2>/dev/null | head -n 80; printf '%s\\n' '--- TOOLCHAIN ---'; for x in bash pkg apt python python3 git node npm clang make cmake ruby perl java javac gradle adb gh; do command -v \$x 2>/dev/null || true; done",
                null, 90, "ملخص مساحة العمل")
            "agent_memory_save" -> {
                val project = args.optString("project_key").trim()
                val title = args.optString("title").trim()
                val content = args.optString("content").trim()
                if (content.contains(Regex("(?i)(api[_ -]?key|access[_ -]?token|refresh[_ -]?token|password)\\s*[:=]"))) {
                    error("رفض حفظ بيانات اعتماد أو أسرار في ذاكرة المشروع.")
                } else {
                    val saved = AgentKnowledgeStore(activity).saveMemory(project, title, content, args.optString("tags"))
                    JSONObject().put("ok", saved).put("project_key", project).put("title", title).toString()
                }
            }
            "agent_memory_search" -> {
                val items = AgentKnowledgeStore(activity).searchMemory(
                    args.optString("query"), args.optString("project_key"), 20
                )
                JSONObject().put("memories", items).put("count", items.length()).toString()
            }
            "agent_skill_save" -> {
                val saved = AgentKnowledgeStore(activity).saveSkill(
                    args.optString("name"), args.optString("description"),
                    args.optString("instructions"), args.optString("tags")
                )
                JSONObject().put("ok", saved).put("name", args.optString("name")).toString()
            }
            "agent_skill_list" -> {
                val items = AgentKnowledgeStore(activity).listSkills(args.optString("query"), 50)
                JSONObject().put("skills", items).put("count", items.length()).toString()
            }
            "agent_artifact_register" -> registerArtifact(activity, args)
            "agent_artifact_search" -> {
                val items = AgentArtifactStore(activity).search(args.optString("query"), args.optString("project_key"), 50)
                JSONObject().put("artifacts", items).put("count", items.length()).toString()
            }
            "agent_artifact_preview" -> previewArtifact(activity, args)
            "agent_artifact_open" -> openArtifact(activity, args, approve)
            "termux_list_jobs" -> runTermux(activity, listJobsCommand(), null, 35, "قائمة عمليات الوكيل")
            "termux_recover_jobs" -> recoverJobs(activity)
            "termux_list_saved_tasks" -> { val tasks = AgentTaskStore(activity).recentTasks(100); JSONObject().put("tasks", tasks).put("count", tasks.length()).toString() }
            "termux_list_workspaces" -> runTermux(activity,
                "d=" + quote(TERMUX_HOME + "/.chatgpt-agent/workspaces") + "; if [ -d \$d ]; then for f in \$d/*.json; do [ -f \"\$f\" ] || continue; cat \"\$f\"; printf '\\n'; done; else echo 'NO_WORKSPACES'; fi",
                null, 30, "قائمة المشاريع المحفوظة")
            "termux_remember_workspace" -> rememberWorkspace(activity, args)
            "termux_write_file" -> writeFile(activity, args, approve)
            "termux_delete_path" -> deletePath(activity, args, approve)
            "termux_run_command" -> {
                val command = args.optString("command").trim()
                val cwdRaw = args.optString("cwd").trim().takeIf { it.isNotBlank() }
                val cwd = if (cwdRaw == null) null else TermuxAgentPolicy.normalizeWorkspacePath(cwdRaw)
                    ?: return error("Working directory is outside the approved workspace or contains an unsafe path.")
                val timeout = args.optInt("timeout_seconds", 90).coerceIn(1, 180)
                if (command.isBlank() || command.length > 20_000) return error("Command must contain 1–20000 characters.")
                if (TermuxAgentPolicy.requiresApproval(command) && !approve("الأمر قد يحذف بيانات أو يرفع الصلاحيات أو ينقل بيانات إلى الخارج. هل تسمح؟\n\n${command.take(1600)}")) {
                    error("User declined the command.")
                } else runTermux(activity, workspaceCommand(command, cwd), null, timeout, "تنفيذ أمر Termux")
            }
            "termux_start_job" -> {
                val command = args.optString("command").trim()
                val cwdRaw = args.optString("cwd").trim().takeIf { it.isNotBlank() }
                val cwd = if (cwdRaw == null) TERMUX_HOME else TermuxAgentPolicy.normalizeWorkspacePath(cwdRaw)
                    ?: return error("Working directory is outside the approved workspace or contains an unsafe path.")
                if (command.isBlank() || command.length > 20_000) return error("Command must contain 1–20000 characters.")
                if (TermuxAgentPolicy.requiresApproval(command) && !approve("This command may delete data, escalate privileges or transfer data outside. Allow it?\n\n" + command.take(1600))) {
                    error("User declined the command.")
                } else startJob(activity, command, cwd)
            }
            "termux_get_job_status" -> {
                val id = validJobId(args.optString("job_id")) ?: return error("Invalid job_id.")
                val dir = JOBS_HOME + "/" + id
                val waitSeconds = args.optInt("wait_seconds", 3).coerceIn(1, 10)
                val command = "sleep " + waitSeconds + "; printf 'TASK_ID='; cat " + quote(dir + "/task_id") + " 2>/dev/null || true; " +
                    "if [ -f " + quote(dir + "/exit_code") + " ]; then printf '\\nSTATE=completed\\nEXIT_CODE='; cat " + quote(dir + "/exit_code") +
                    "; elif [ -f " + quote(dir + "/pid") + " ] && kill -0 \$(cat " + quote(dir + "/pid") + ") 2>/dev/null; then printf '\\nSTATE=running\\n'; else printf '\\nSTATE=unknown\\n'; fi; printf '\\n--- LATEST OUTPUT ---\\n'; tail -n 120 " + quote(dir + "/output.log") + " 2>/dev/null || true"
                val statusResult = runTermux(activity, command, null, 25, "متابعة عملية Termux")
                try {
                    val output = JSONObject(statusResult).optString("stdout")
                    val taskId = Regex("TASK_ID=([0-9a-fA-F-]{32,36})").find(output)?.groupValues?.get(1)
                    val state = Regex("STATE=(running|completed|unknown)").find(output)?.groupValues?.get(1)
                    val exitCode = Regex("EXIT_CODE=(\\d+)").find(output)?.groupValues?.get(1)
                    if (taskId != null && state != null) {
                        val durableState = when {
                            state == "completed" && exitCode == "0" -> AgentTaskStore.STATUS_COMPLETED
                            state == "completed" -> AgentTaskStore.STATUS_FAILED
                            state == "running" -> AgentTaskStore.STATUS_RUNNING
                            else -> AgentTaskStore.STATUS_UNKNOWN
                        }
                        AgentTaskStore(activity).updateTask(taskId, durableState, output.take(6000))
                    }
                } catch (_: Exception) { }
                statusResult
            }
            "termux_stop_job" -> {
                val id = validJobId(args.optString("job_id")) ?: return error("Invalid job_id.")
                if (!approve("هل توافق على إرسال إشارة إيقاف لعملية Termux رقم " + id + "؟")) return error("User declined stopping the job.")
                val dir = JOBS_HOME + "/" + id
                val command = "if [ -f " + quote(dir + "/pid") + " ]; then p=\$(cat " + quote(dir + "/pid") + "); pkill -TERM -P \$p 2>/dev/null || true; kill -TERM \$p 2>/dev/null && echo STOP_SIGNAL_SENT || echo PROCESS_NOT_RUNNING; else echo JOB_NOT_FOUND; fi"
                runTermux(activity, command, null, 20, "إيقاف عملية Termux")
            }
            "termux_list_directory" -> {
                val pathValue = args.optString("path").trim().ifBlank { TERMUX_HOME }
                val path = TermuxAgentPolicy.normalizeWorkspacePath(pathValue)
                    ?: return error("المسار خارج مساحة العمل المسموحة أو يحتوي على ..")
                runTermux(activity, guardedExistingPath(path, "ls -la -- \$TARGET"), null, 30, "عرض مجلد Termux")
            }
            "termux_read_file" -> {
                val path = TermuxAgentPolicy.normalizeWorkspacePath(args.optString("path").trim())
                    ?: return error("قراءة الملفات متاحة داخل Termux home أو shared storage فقط.")
                if (TermuxAgentPolicy.isSensitivePath(path) && !approve("الملف قد يحتوي مفاتيح أو بيانات دخول. هل تسمح بقراءته؟\n$path")) error("User declined sensitive file access.")
                else runTermux(activity, guardedExistingPath(path, "cat -- \$TARGET"), null, 45, "قراءة ملف Termux")
            }
            "termux_installed_packages" -> runTermux(activity, "dpkg-query -W 2>/dev/null | head -n 300", null, 45, "قائمة حزم Termux")
            "termux_search_packages" -> {
                val q = args.optString("query").trim()
                if (q.isBlank()) return error("Search query is required.")
                runTermux(activity, "apt-cache search -- ${quote(q)} | head -n 100", null, 60, "البحث عن حزم Termux")
            }
            "termux_install_package" -> {
                val pkg = args.optString("package").trim()
                if (!pkg.matches(Regex("[a-z0-9][a-z0-9+.-]{0,63}"))) return error("Invalid Termux package name.")
                if (!approve("سيتم تثبيت حزمة Termux من مستودعات pkg الرسمية. هل توافق؟\n$pkg")) error("User declined the installation.")
                else runTermux(activity, "pkg install -y " + quote(pkg) + " 2>&1 | tail -n 40", null, 170, "تثبيت حزمة Termux")
            }
            "termux_create_tool" -> createTool(activity, args, approve)
            "termux_list_tools" -> runTermux(activity, "d=" + quote(TOOLS_HOME) + "; [ -d \"\$d\" ] || { echo NO_TOOLS; exit 0; }; for m in \"\$d\"/*/manifest.json; do [ -f \"\$m\" ] || continue; cat \"\$m\"; printf '\\n'; done", null, 30, "قائمة أدوات المصنع")
            "termux_run_tool" -> runToolFromFactory(activity, args)
            else -> error("Tool not available: $name")
        }
    } catch (e: Exception) { error(e.message ?: e.javaClass.simpleName) }
    }

    private fun webFetch(args: JSONObject): String {
        val value = args.optString("url").trim()
        val uri = Uri.parse(value)
        if (uri.scheme != "https" || uri.host.isNullOrBlank()) return error("Only valid HTTPS URLs are allowed.")
        val conn = (URL(value).openConnection() as HttpsURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 20_000
            readTimeout = 30_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "ChatGPTNativeAndroid/agent")
            setRequestProperty("Accept", "text/html,text/plain,application/json;q=0.9,*/*;q=0.5")
        }
        return try {
            val code = conn.responseCode
            val contentType = conn.contentType.orEmpty()
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val out = java.io.ByteArrayOutputStream()
            var total = 0
            if (stream != null) stream.use { input ->
                val buffer = ByteArray(8192)
                while (total < MAX_FETCH_BYTES) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    val take = minOf(read, MAX_FETCH_BYTES - total)
                    out.write(buffer, 0, take)
                    total += take
                }
            }
            var text = out.toString(Charsets.UTF_8.name())
            if (contentType.contains("html")) text = stripHtml(text)
            val textTruncated = text.length > MAX_FETCH_CHARS
            val safeText = if (textTruncated) text.take(MAX_FETCH_CHARS) else text
            JSONObject().put("ok", code in 200..299).put("http_status", code)
                .put("url", value).put("content_type", contentType)
                .put("text", safeText)
                .put("truncated", textTruncated || total >= MAX_FETCH_BYTES)
                .toString()
        } catch (e: Exception) {
            error("تعذر جلب الصفحة: " + (e.message ?: e.javaClass.simpleName))
        } finally {
            conn.disconnect()
        }
    }

    private fun stripHtml(html: String): String =
        html.replace(Regex("(?is)<(script|style)[^>]*>.*?</\\1>"), " ")
            .replace(Regex("(?s)<[^>]+>"), " ")
            .replace(Regex("[ \\t\\r]+"), " ")
            .replace(Regex("\\n\\s*\\n+"), "\n\n")
            .trim()

    private fun startJob(a: Activity, command: String, cwd: String): String {
        val id = UUID.randomUUID().toString().replace("-", "")
        val dir = JOBS_HOME + "/" + id
        val durableTaskId = try {
            AgentTaskStore(a).createTask(
                "Termux background job",
                "job_id=$id\njob_dir=$dir\nworking_directory=$cwd\ncommand=${command.take(6000)}",
                AgentTaskStore.STATUS_RUNNING
            )
        } catch (e: Exception) {
            return error("تعذر حفظ المهمة قبل تشغيلها: ${e.message ?: "database error"}")
        }
        val runner = "cd -- \"\$1\" || { printf '125\\n' > \"\$2/exit_code\"; exit 0; }; TARGET=\$(pwd -P); " +
            workspaceCase() + "; ( eval \"\$3\" ); rc=\$?; printf '%s\\n' \"\$rc\" > \"\$2/exit_code\""
        val launch = "mkdir -p " + quote(dir) + " && printf '%s' " + quote(durableTaskId) + " > " + quote(dir + "/task_id") +
            " && { nohup bash -c " + quote(runner) + " _ " + quote(cwd) + " " + quote(dir) + " " + quote(command) +
            " > " + quote(dir + "/output.log") + " 2>&1 < /dev/null & p=\$!; printf '%s\\n' \"\$p\" > " + quote(dir + "/pid") + "; printf '%s' \"\$p\"; }"
        val result = TermuxAgentBridge.run(a, launch, null, 25)
        if (!result.optBoolean("ok")) {
            AgentTaskStore(a).updateTask(durableTaskId, AgentTaskStore.STATUS_FAILED, result.toString())
            return result.put("job_id", id).put("task_id", durableTaskId).toString()
        }
        var monitorStarted = true
        try {
            AgentTaskForegroundService.start(a, durableTaskId)
        } catch (_: Exception) {
            monitorStarted = false
        }
        return JSONObject().put("ok", true).put("job_id", id).put("task_id", durableTaskId)
            .put("pid", result.optString("stdout").trim())
            .put("state", "running").put("working_directory", cwd)
            .put("foreground_monitor_started", monitorStarted)
            .put("message", "Started in Termux and saved to the durable task database. The Android foreground monitor keeps a visible status notification while tasks remain active.").toString()
    }

    private fun validJobId(value: String): String? =
        value.trim().takeIf { TermuxAgentPolicy.isValidJobId(it) }

    private fun runTermux(a: Context, command: String, cwd: String?, timeout: Int, label: String): String {
        val r = TermuxAgentBridge.run(a, command, cwd, timeout)
        r.put("command_label", label)
        return r.toString()
    }

    private const val TERMUX_HOME = TermuxAgentPolicy.HOME
    private const val JOBS_HOME = TERMUX_HOME + "/.chatgpt-agent/jobs"
    private const val WORKSPACES_HOME = TERMUX_HOME + "/.chatgpt-agent/workspaces"
    private const val MAX_FETCH_BYTES = 2_000_000
    private const val MAX_FETCH_CHARS = 60_000

    /** Canonical physical-path check prevents ../ and symlink escapes from the shared workspace. */
    private fun workspaceCase(target: String = "\$TARGET"): String =
        "home_real=\$(realpath -m -- \"\$HOME\"); shared_real=\$(realpath -m -- " + quote(TermuxAgentPolicy.SHARED) + "); " +
            "case \"$target\" in " +
            quote(TERMUX_HOME) + "|" + quote(TERMUX_HOME + "/") + "*|\"\$home_real\"|\"\$home_real\"/*|" +
            quote(TermuxAgentPolicy.SHARED) + "|" + quote(TermuxAgentPolicy.SHARED + "/") + "*|\"\$shared_real\"|\"\$shared_real\"/*|/sdcard|/sdcard/*) " +
            ";; *) echo 'PATH_OUTSIDE_WORKSPACE'; exit 126 ;; esac"

    private fun guardedExistingPath(path: String, action: String): String =
        "TARGET=\$(realpath -e -- " + quote(path) + ") || exit 2; " +
            workspaceCase() + "; " + action

    private fun workspaceCommand(command: String, cwd: String?): String {
        if (cwd == null) return command
        return "cd -- " + quote(cwd) + " || exit 125; TARGET=\$(pwd -P); " +
            workspaceCase() + "; eval " + quote(command)
    }

    private fun listJobsCommand(): String {
        val d = quote(JOBS_HOME)
        return "d=" + d + "; [ -d \$d ] || { echo 'NO_JOBS'; exit 0; }; " +
            "for f in \$d/*/pid; do [ -f \"\$f\" ] || continue; dir=\$(dirname -- \"\$f\"); id=\$(basename -- \"\$dir\"); " +
            "printf 'JOB_ID=%s ' \"\$id\"; p=\$(cat \"\$f\" 2>/dev/null || true); " +
            "if [ -f \"\$dir/exit_code\" ]; then printf 'STATE=completed EXIT_CODE='; cat \"\$dir/exit_code\"; " +
            "elif kill -0 \"\$p\" 2>/dev/null; then printf 'STATE=running\\n'; else printf 'STATE=unknown\\n'; fi; " +
            "tail -n 4 \"\$dir/output.log\" 2>/dev/null | sed 's/^/LOG: /'; done"
    }

    /**
     * Reconciles durable SQLite task rows against Termux's on-disk job journal.
     * This can be called after the Android process has been recreated.
     */
    internal fun recoverPersistedJobs(context: Context): String = recoverJobs(context)

    private fun recoverJobs(a: Context): String {
        val command = "d=" + quote(JOBS_HOME) + "; [ -d \"\$d\" ] || { echo NO_JOBS; exit 0; }; " +
            "for f in \"\$d\"/*/task_id; do [ -f \"\$f\" ] || continue; " +
            "dir=\$(dirname -- \"\$f\"); id=\$(basename -- \"\$dir\"); " +
            "task=\$(cat \"\$f\" 2>/dev/null); " +
            "if [ -f \"\$dir/exit_code\" ]; then state=completed; code=\$(cat \"\$dir/exit_code\"); " +
            "elif [ -f \"\$dir/pid\" ] && kill -0 \"\$(cat \"\$dir/pid\")\" 2>/dev/null; then state=running; code=; " +
            "else state=unknown; code=; fi; " +
            "printf 'TASK=%s|JOB=%s|STATE=%s|EXIT=%s\n' \"\$task\" \"\$id\" \"\$state\" \"\$code\"; done"
        val raw = runTermux(a, command, null, 45, "استعادة المهام بعد إعادة التشغيل")
        return try {
            val output = JSONObject(raw)
            if (!output.optBoolean("ok")) return raw
            val stdout = output.optString("stdout")
            var updated = 0
            stdout.lineSequence().forEach { line ->
                if (!line.startsWith("TASK=")) return@forEach
                val fields = line.split("|")
                val taskId = fields.getOrNull(0)?.substringAfter("TASK=")?.trim().orEmpty()
                val jobId = fields.getOrNull(1)?.substringAfter("JOB=")?.trim().orEmpty()
                val state = fields.getOrNull(2)?.substringAfter("STATE=")?.trim().orEmpty()
                val exit = fields.getOrNull(3)?.substringAfter("EXIT=")?.trim().orEmpty()
                if (taskId.isBlank() || !TermuxAgentPolicy.isValidJobId(jobId)) return@forEach
                val durableState = when {
                    state == "running" -> AgentTaskStore.STATUS_RUNNING
                    state == "completed" && exit == "0" -> AgentTaskStore.STATUS_COMPLETED
                    state == "completed" -> AgentTaskStore.STATUS_FAILED
                    else -> AgentTaskStore.STATUS_UNKNOWN
                }
                if (AgentTaskStore(a).updateTask(taskId, durableState, "job_id=$jobId\nexit_code=$exit")) updated++
            }
            output.put("reconciled_tasks", updated)
                .put("message", "تمت مطابقة سجلات Termux مع قاعدة المهام الدائمة.")
                .toString()
        } catch (e: Exception) {
            error("تعذرت استعادة سجل المهام: ${e.message ?: "unknown error"}")
        }
    }

    private fun rememberWorkspace(a: Activity, args: JSONObject): String {
        val path = TermuxAgentPolicy.normalizeWorkspacePath(args.optString("path"))
            ?: return error("مسار المشروع خارج مساحة العمل المسموحة أو غير صالح.")
        val label = args.optString("label").trim().take(100)
        val notes = args.optString("notes").trim().take(2000)
        if (label.isBlank()) return error("Project label is required.")
        val record = JSONObject().put("path", path).put("label", label).put("notes", notes)
            .put("updated_at", java.time.OffsetDateTime.now().toString())
        val encoded = android.util.Base64.encodeToString(record.toString().toByteArray(Charsets.UTF_8), android.util.Base64.NO_WRAP)
        val hash = java.security.MessageDigest.getInstance("SHA-256").digest(path.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it.toInt() and 0xff) }
        val file = WORKSPACES_HOME + "/" + hash + ".json"
        val command = "mkdir -p " + quote(WORKSPACES_HOME) + " && printf '%s' " + quote(encoded) +
            " | base64 -d > " + quote(file) + " && echo WORKSPACE_SAVED"
        return runTermux(a, command, null, 25, "حفظ ذاكرة المشروع")
    }

    private fun writeFile(a: Activity, args: JSONObject, approve: (String) -> Boolean): String {
        val path = TermuxAgentPolicy.normalizeWorkspacePath(args.optString("path"))
            ?: return error("مسار الملف خارج مساحة العمل المسموحة أو غير صالح.")
        if (TermuxAgentPolicy.isWorkspaceRoot(path)) return error("لا يمكن استبدال جذر مساحة العمل بملف.")
        val content = args.optString("content")
        if (content.length > 120_000) return error("حجم الملف يتجاوز 120000 حرف.")
        if (TermuxAgentPolicy.isSensitivePath(path) &&
            !approve("الملف يبدو حساساً وقد يحتوي بيانات دخول. هل تسمح بكتابته؟\n$path")) {
            return error("User declined sensitive file write.")
        }
        val parent = path.substringBeforeLast('/', "")
        val name = path.substringAfterLast('/')
        val parentPath = TermuxAgentPolicy.normalizeWorkspacePath(parent) ?: return error("Invalid parent directory.")
        val encoded = android.util.Base64.encodeToString(content.toByteArray(Charsets.UTF_8), android.util.Base64.NO_WRAP)
        val tempName = "." + name + ".chatgpt-" + UUID.randomUUID().toString().replace("-", "") + ".tmp"
        val command = "mkdir -p -- " + quote(parentPath) + " || exit 2; p=\$(realpath -m -- " + quote(parentPath) +
            ") || exit 2; " + workspaceCase("\$p") + "; tmp=\$p/" + quote(tempName) +
            "; dest=\$p/" + quote(name) + "; printf '%s' " + quote(encoded) +
            " | base64 -d > \"\$tmp\" && mv -f -- \"\$tmp\" \"\$dest\" && echo FILE_WRITTEN"
        return runTermux(a, command, null, 40, "كتابة ملف Termux")
    }

    private fun deletePath(a: Activity, args: JSONObject, approve: (String) -> Boolean): String {
        val path = TermuxAgentPolicy.normalizeWorkspacePath(args.optString("path"))
            ?: return error("المسار خارج مساحة العمل المسموحة أو غير صالح.")
        if (TermuxAgentPolicy.isWorkspaceRoot(path)) return error("حذف جذر مساحة العمل ممنوع.")
        if (!approve("سيتم حذف هذا المسار نهائياً من مساحة العمل. هل توافق؟\n$path")) return error("User declined deletion.")
        val command = "TARGET=\$(realpath -e -- " + quote(path) + ") || exit 2; " + workspaceCase() +
            "; rm -rf -- \$TARGET && echo PATH_DELETED"
        return runTermux(a, command, null, 45, "حذف ملف أو مجلد")
    }

    private fun registerArtifact(a: Activity, args: JSONObject): String {
        val path = TermuxAgentPolicy.normalizeWorkspacePath(args.optString("path").trim())
            ?: return error("مسار الملف خارج مساحة العمل المسموحة أو غير صالح.")
        if (TermuxAgentPolicy.isSensitivePath(path)) return error("رفض فهرسة ملف حساس أو محتمل احتواؤه على بيانات اعتماد.")
        val command = guardedExistingPath(path,
            "if [ ! -f \$TARGET ]; then echo NOT_A_FILE; exit 2; fi; " +
            "printf '%s|' \$(stat -c %s -- \$TARGET); printf '%s|' \$(stat -c %Y -- \$TARGET); " +
            "file -b --mime-type -- \$TARGET")
        val raw = runTermux(a, command, null, 25, "فهرسة مخرج")
        return try {
            val result = JSONObject(raw)
            if (!result.optBoolean("ok")) return raw
            val fields = result.optString("stdout").trim().split("|", limit = 3)
            if (fields.size != 3) return error("تعذر قراءة بيانات الملف الوصفية.")
            val size = fields[0].toLongOrNull() ?: return error("حجم الملف غير صالح.")
            val modified = (fields[1].toLongOrNull() ?: 0L) * 1000L
            val mime = fields[2].trim().ifBlank { "application/octet-stream" }
            val name = path.substringAfterLast('/')
            val preview = when {
                mime.startsWith("text/") || mime.contains("json") || mime.contains("xml") ||
                    mime.contains("javascript") || mime.contains("x-shellscript") -> "text"
                mime.startsWith("image/") -> "image"
                mime == "application/pdf" -> "pdf"
                mime.startsWith("video/") -> "video"
                else -> "binary"
            }
            val saved = AgentArtifactStore(a).register(path, name, mime, size, modified,
                args.optString("project_key"), args.optString("task_id"), preview)
            JSONObject().put("ok", saved).put("path", path).put("name", name)
                .put("mime_type", mime).put("size_bytes", size).put("modified_at", modified)
                .put("preview_type", preview).toString()
        } catch (e: Exception) { error("تعذر تسجيل المخرج: " + (e.message ?: "unknown error")) }
    }

    private fun previewArtifact(a: Activity, args: JSONObject): String {
        val id = args.optString("artifact_id").trim()
        if (id.isBlank() || id.length > 80) return error("Invalid artifact_id.")
        val item = AgentArtifactStore(a).findById(id)
            ?: return error("لم يتم العثور على المخرج المسجل.")
        if (item.optString("preview_type") != "text") return error("هذا الملف ليس نصياً؛ لا يمكن عرضه كنص.")
        val path = TermuxAgentPolicy.normalizeWorkspacePath(item.optString("path"))
            ?: return error("مسار الملف لم يعد صالحاً.")
        val command = guardedExistingPath(path, "head -c 24000 -- \$TARGET")
        val raw = runTermux(a, command, null, 25, "معاينة ملف")
        return try {
            val result = JSONObject(raw)
            if (!result.optBoolean("ok")) raw else JSONObject()
                .put("ok", true).put("artifact", item).put("preview", result.optString("stdout").take(24000))
                .put("truncated", result.optString("stdout").length >= 24000).toString()
        } catch (e: Exception) { error("تعذرت معاينة الملف: " + (e.message ?: "unknown error")) }
    }

    private fun openArtifact(a: Activity, args: JSONObject, approve: (String) -> Boolean): String {
        val id = args.optString("artifact_id").trim()
        if (id.isBlank() || id.length > 80) return error("Invalid artifact_id.")
        val item = AgentArtifactStore(a).findById(id)
            ?: return error("لم يتم العثور على المخرج المسجل.")
        val path = TermuxAgentPolicy.normalizeWorkspacePath(item.optString("path"))
            ?: return error("مسار الملف لم يعد صالحاً.")
        if (TermuxAgentPolicy.isSensitivePath(path)) return error("رفض فتح مسار مصنف كملف حساس.")
        if (!approve("سيتم فتح الملف في تطبيق خارجي على الجهاز. هل تسمح؟\n" + item.optString("name"))) {
            return error("User declined opening the artifact.")
        }
        val command = guardedExistingPath(path,
            "if [ ! -f \$TARGET ]; then echo FILE_NOT_FOUND; exit 2; fi; " +
                "command -v termux-open >/dev/null 2>&1 || { echo TERMUX_OPEN_MISSING; exit 127; }; " +
                "termux-open \$TARGET")
        val raw = runTermux(a, command, null, 30, "فتح ملف من المكتبة")
        return try {
            val result = JSONObject(raw)
            if (result.optBoolean("ok")) JSONObject().put("ok", true)
                .put("opened", true).put("artifact", item)
                .put("message", "تم إرسال الملف إلى عارض Android الافتراضي.").toString()
            else raw
        } catch (_: Exception) { raw }
    }

    private const val TOOLS_HOME = TERMUX_HOME + "/.chatgpt-agent/tools"
    private val TOOL_NAME = Regex("[a-z][a-z0-9_-]{1,39}")

    private fun createTool(a: Activity, args: JSONObject, approve: (String) -> Boolean): String {
        val name = args.optString("name").trim()
        if (!name.matches(TOOL_NAME)) return error("اسم الأداة يجب أن يبدأ بحرف إنجليزي صغير ويحتوي أحرفاً وأرقاماً و_ أو - فقط.")
        val entry = args.optString("entry").trim()
        if (!entry.matches(Regex("[A-Za-z0-9_][A-Za-z0-9_.-]{0,40}"))) return error("اسم ملف الأداة غير صالح.")
        val source = args.optString("source")
        if (source.isBlank() || source.length > 60_000) return error("مصدر الأداة فارغ أو يتجاوز 60000 حرف.")
        val runCommand = args.optString("run_command").trim()
        val testCommand = args.optString("test_command").trim()
        if (runCommand.isBlank() || runCommand.length > 500) return error("أمر التشغيل مطلوب ولا يتجاوز 500 حرف.")
        if (testCommand.isBlank() || testCommand.length > 2000) return error("أمر الاختبار مطلوب؛ لا تُحفظ أداة بلا اختبار.")
        val risky = TermuxAgentPolicy.requiresApproval(testCommand) || TermuxAgentPolicy.requiresApproval(runCommand)
        if (risky && !approve("الأداة تحتوي أمراً قد يحذف بيانات أو يرفع الصلاحيات أو ينقل بيانات. هل تسمح؟\n\nتشغيل: ${runCommand.take(400)}\nاختبار: ${testCommand.take(800)}")) {
            return error("User declined the tool's commands.")
        }
        val dir = toolDir(name)
        val manifest = JSONObject().put("name", name).put("description", args.optString("description").take(500))
            .put("entry", entry).put("run_command", runCommand)
            .put("created_at", java.time.OffsetDateTime.now().toString())
        fun enc(s: String) = android.util.Base64.encodeToString(s.toByteArray(Charsets.UTF_8), android.util.Base64.NO_WRAP)
        val command = "mkdir -p -- " + quote(dir) + " && rm -f -- " + quote("$dir/TESTED") +
            " && printf '%s' " + quote(enc(source)) + " | base64 -d > " + quote("$dir/$entry") +
            " && printf '%s' " + quote(enc(runCommand)) + " | base64 -d > " + quote("$dir/run.txt") +
            " && printf '%s' " + quote(enc(manifest.toString(2))) + " | base64 -d > " + quote("$dir/manifest.json") +
            " || exit 2; cd -- " + quote(dir) + " || exit 2; TARGET=\$(pwd -P); " + workspaceCase() +
            "; ( eval " + quote(testCommand) + " ) && touch " + quote("$dir/TESTED") + " && echo TOOL_TESTED_OK"
        val raw = runTermux(a, command, null, 170, "إنشاء أداة في المصنع واختبارها")
        return try {
            val result = JSONObject(raw)
            val out = result.optString("stdout")
            val tested = out.contains("TOOL_TESTED_OK")
            JSONObject().put("ok", tested).put("name", name).put("tested", tested)
                .put("message", if (tested) "الأداة محفوظة ونجح اختبارها؛ يمكن تشغيلها الآن." else "الاختبار لم ينجح؛ الأداة غير مفعّلة حتى ينجح اختبارها.")
                .put("test_output", out.take(4000)).put("test_error", result.optString("stderr").take(2000)).toString()
        } catch (e: Exception) { error("تعذر تسجيل نتيجة الأداة: " + (e.message ?: "unknown error")) }
    }

    private fun toolDir(name: String) = TOOLS_HOME + "/" + name

    private fun runToolFromFactory(a: Activity, args: JSONObject): String {
        val name = args.optString("name").trim()
        if (!name.matches(TOOL_NAME)) return error("اسم الأداة غير صالح.")
        val argsJson = args.optString("arguments", "{}").take(4000)
        val dir = toolDir(name)
        val command = "d=" + quote(dir) + "; [ -f \"\$d/TESTED\" ] || { echo TOOL_NOT_TESTED; exit 3; }; " +
            "cd -- \"\$d\" || exit 2; TARGET=\$(pwd -P); " + workspaceCase() + "; " +
            "export TOOL_ARGS=" + quote(argsJson) + "; eval \"\$(cat -- run.txt)\""
        return runTermux(a, command, null, 170, "تشغيل أداة من المصنع: $name")
    }

    private fun quote(s: String) = TermuxAgentPolicy.shellQuote(s)
    private fun error(message: String) = JSONObject().put("ok", false).put("error", message).toString()
}
