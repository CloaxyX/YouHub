package com.fastaccess.ui.modules.repos.home

import android.annotation.SuppressLint
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.UnderlineSpan
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.widget.NestedScrollView
import com.bumptech.glide.Glide
import com.fastaccess.R
import com.fastaccess.data.entity.Repo
import com.fastaccess.data.entity.dao.PinnedReposDao
import com.fastaccess.helper.ActivityHelper
import com.fastaccess.helper.BundleConstant
import com.fastaccess.helper.PrefGetter
import com.fastaccess.helper.RxHelper
import com.fastaccess.provider.rest.RestProvider
import com.fastaccess.ui.modules.repos.RepoPagerActivity
import com.fastaccess.ui.modules.repos.RepoPagerMvp
import com.google.android.material.chip.ChipGroup
import com.google.android.material.imageview.ShapeableImageView
import io.reactivex.Observable
import io.reactivex.android.schedulers.AndroidSchedulers
import io.reactivex.disposables.CompositeDisposable
import io.reactivex.schedulers.Schedulers
import org.json.JSONArray
import org.json.JSONObject

/**
 * GitHub-like repository home page (Code tab). Other tabs open the classic repo screen.
 */
class RepoHomeActivity : AppCompatActivity() {

    private data class FileItem(val name: String, val path: String, val isDir: Boolean)

    private val disposables = CompositeDisposable()
    private var owner = ""
    private var name = ""
    private var enterprise = false
    private var repo: Repo? = null
    private var branch = ""
    private var starred = false
    private var watching = false
    private var pinned = false
    private var parentFull: String? = null
    private var parentBranch: String? = null
    private var canonicalUrl = ""

    private lateinit var scroll: NestedScrollView
    private lateinit var starIcon: ImageView
    private lateinit var pinIcon: ImageView
    private lateinit var pinLabel: TextView
    private lateinit var watchLabel: TextView
    private lateinit var watchCount: TextView
    private lateinit var forkCount: TextView
    private lateinit var branchLabel: TextView
    private lateinit var filesList: LinearLayout
    private lateinit var readme: WebView
    private lateinit var statusView: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_repo_home)
        val extras = intent?.extras
        name = extras?.getString(BundleConstant.ID) ?: ""
        owner = extras?.getString(BundleConstant.EXTRA_TWO) ?: ""
        enterprise = extras?.getBoolean(BundleConstant.IS_ENTERPRISE, PrefGetter.isEnterprise)
            ?: PrefGetter.isEnterprise
        if (name.isEmpty() || owner.isEmpty()) {
            finish()
            return
        }
        canonicalUrl = "https://github.com/$owner/$name"
        scroll = findViewById(R.id.ghScroll)
        starIcon = findViewById(R.id.ghStarIcon)
        pinIcon = findViewById(R.id.ghPinIcon)
        pinLabel = findViewById(R.id.ghPinLabel)
        watchLabel = findViewById(R.id.ghWatchLabel)
        watchCount = findViewById(R.id.ghWatchCount)
        forkCount = findViewById(R.id.ghForkCount)
        branchLabel = findViewById(R.id.ghBranchLabel)
        filesList = findViewById(R.id.ghFilesList)
        readme = findViewById(R.id.ghReadme)
        statusView = findViewById(R.id.ghStatus)

        findViewById<TextView>(R.id.ghTitleOwner).text = owner
        findViewById<TextView>(R.id.ghTitleRepo).text = name
        findViewById<TextView>(R.id.ghRepoName).text = name
        findViewById<TextView>(R.id.ghDesc).apply {
            text = "No description, website, or topics provided."
            setTypeface(null, Typeface.ITALIC)
        }
        branchLabel.text = "…"
        setupReadmeWebView()
        setupClicks()
        load()
    }

    override fun onDestroy() {
        disposables.clear()
        if (::readme.isInitialized) {
            readme.stopLoading()
            readme.destroy()
        }
        super.onDestroy()
    }

    // ------------------------------------------------------------------ setup

    private fun setupClicks() {
        findViewById<View>(R.id.ghBack).setOnClickListener { finish() }
        findViewById<View>(R.id.ghMenu).setOnClickListener { showRepoMenu(it) }
        findViewById<View>(R.id.ghBtnRepoMore).setOnClickListener { showFilesMenu(it) }
        findViewById<View>(R.id.ghTabIssues).setOnClickListener { openClassic(RepoPagerMvp.ISSUES) }
        findViewById<View>(R.id.ghTabPulls).setOnClickListener { openClassic(RepoPagerMvp.PULL_REQUEST) }
        findViewById<View>(R.id.ghTabMore).setOnClickListener { showMoreTabs(it) }
        findViewById<View>(R.id.ghBtnPin).setOnClickListener { togglePin() }
        findViewById<View>(R.id.ghBtnWatch).setOnClickListener { toggleWatch() }
        findViewById<View>(R.id.ghBtnFork).setOnClickListener { confirmFork() }
        findViewById<View>(R.id.ghBtnStar).setOnClickListener { toggleStar() }
        findViewById<View>(R.id.ghAboutGear).setOnClickListener { openWeb("$canonicalUrl/settings") }
        findViewById<View>(R.id.ghRowReadme).setOnClickListener {
            val card = findViewById<View>(R.id.ghReadmeCard)
            scroll.smoothScrollTo(0, card.top)
        }
        findViewById<View>(R.id.ghRowLicense).setOnClickListener { openWeb("$canonicalUrl/blob/$branch/LICENSE") }
        findViewById<View>(R.id.ghRowActivity).setOnClickListener { openWeb("$canonicalUrl/activity") }
        findViewById<View>(R.id.ghBtnBranch).setOnClickListener { showBranches(it) }
        findViewById<View>(R.id.ghBtnCode).setOnClickListener { showCodeMenu(it) }
        findViewById<View>(R.id.ghViewAll).setOnClickListener { openClassic(RepoPagerMvp.CODE) }
        findViewById<View>(R.id.ghCommitHistory).setOnClickListener { openWeb("$canonicalUrl/commits/$branch") }
        findViewById<View>(R.id.ghBtnContribute).setOnClickListener { showContributeMenu(it) }
        findViewById<View>(R.id.ghBtnSync).setOnClickListener { showSyncMenu(it) }
        findViewById<View>(R.id.ghReleaseLink).setOnClickListener {
            openWeb(if (hasReleases) "$canonicalUrl/releases" else "$canonicalUrl/releases/new")
        }
        findViewById<View>(R.id.ghPackagesLink).setOnClickListener { openWeb("$canonicalUrl/packages") }
    }

    private var hasReleases = false

    @SuppressLint("SetJavaScriptEnabled")
    private fun setupReadmeWebView() {
        readme.setBackgroundColor(Color.TRANSPARENT)
        readme.isVerticalScrollBarEnabled = false
        readme.isHorizontalScrollBarEnabled = false
        readme.overScrollMode = View.OVER_SCROLL_NEVER
        readme.settings.javaScriptEnabled = true
        readme.settings.domStorageEnabled = false
        readme.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                val url = request?.url?.toString() ?: return true
                if (url.startsWith("http")) openWeb(url)
                return true
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                view?.evaluateJavascript("(function(){return document.body.scrollHeight;})()") { v ->
                    val h = v?.toFloatOrNull() ?: return@evaluateJavascript
                    val lp = readme.layoutParams
                    lp.height = (h * resources.displayMetrics.density).toInt() + 8
                    readme.layoutParams = lp
                }
            }
        }
    }

    // ------------------------------------------------------------------ loading

    private fun svc() = RestProvider.getRepoService(enterprise)

    private fun load() {
        disposables.add(
            RxHelper.getObservable(svc().getRepo(owner, name)).subscribe({ r ->
                repo = r
                branch = r.defaultBranch ?: "master"
                bindRepo(r)
                loadBranchContent()
                loadSideInfo()
                loadStates()
            }, {
                it.printStackTrace()
                showStatus("Couldn't load the repository")
            })
        )
    }

    private fun showStatus(text: String) {
        statusView.text = text
        statusView.visibility = View.VISIBLE
    }

    private fun bindRepo(r: Repo) {
        canonicalUrl = r.htmlUrl ?: canonicalUrl
        Glide.with(this).load(r.owner?.avatarUrl).circleCrop()
            .into(findViewById<ShapeableImageView>(R.id.ghOwnerAvatar))
        findViewById<TextView>(R.id.ghVisibility).text = if (r.privateX) "Private" else "Public"
        if (!r.description.isNullOrBlank()) {
            findViewById<TextView>(R.id.ghDesc).apply {
                text = r.description
                setTypeface(null, Typeface.NORMAL)
            }
        }
        val license = r.license?.name
        findViewById<TextView>(R.id.ghRowLicense).text = if (license.isNullOrBlank()) "License" else license
        watchCount.text = r.subsCount.toString()
        forkCount.text = r.forksCount.toString()
        findViewById<TextView>(R.id.ghCountStars).text = styledCount(r.stargazersCount.toString(), " stars")
        findViewById<TextView>(R.id.ghCountWatching).text = styledCount(r.subsCount.toString(), " watching")
        findViewById<TextView>(R.id.ghCountForks).text = styledCount(r.forksCount.toString(), " forks")
        branchLabel.text = branch

        val parent = r.parent
        if (r.fork && parent != null && parent.fullName != null) {
            parentFull = parent.fullName
            parentBranch = parent.defaultBranch ?: "master"
            val tv = findViewById<TextView>(R.id.ghForkedFrom)
            val sb = SpannableStringBuilder("forked from ${parent.fullName}")
            val start = "forked from ".length
            sb.setSpan(ForegroundColorSpan(Color.parseColor("#4493F8")), start, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            sb.setSpan(UnderlineSpan(), start, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            tv.text = sb
            tv.visibility = View.VISIBLE
            tv.setOnClickListener {
                val p = parent.fullName!!.split("/")
                if (p.size == 2) startActivity(RepoPagerActivity.createIntent(this, p[1], p[0]))
            }
            findViewById<TextView>(R.id.ghTitleRepo).setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.gh_ic_fork, 0, 0, 0)
        }
    }

    private fun styledCount(number: String, label: String): CharSequence {
        val sb = SpannableStringBuilder(number + label)
        sb.setSpan(android.text.style.StyleSpan(Typeface.BOLD), 0, number.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        sb.setSpan(ForegroundColorSpan(Color.parseColor("#E6EDF3")), 0, number.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        return sb
    }

    private fun loadStates() {
        disposables.add(
            RxHelper.getObservable(svc().checkStarring(owner, name))
                .subscribe({ starred = it.code() == 204; bindStar() }, { })
        )
        disposables.add(
            RxHelper.getObservable(svc().isWatchingRepo(owner, name))
                .subscribe({ watching = it.isSubscribed; bindWatch() }, { })
        )
        disposables.add(
            RxHelper.getSingle(PinnedReposDao.isPinned("$owner/$name"))
                .subscribe({ pinned = it; bindPin() }, { })
        )
    }

    private fun loadBranchContent() {
        branchLabel.text = branch
        loadFiles()
        loadLatestCommit()
        loadReadme()
        loadForkBanner()
    }

    private fun loadFiles() {
        filesList.removeAllViews()
        disposables.add(
            RxHelper.getObservable(
                svc().getRootContents(owner, name, branch).map { body ->
                    // the REST converter wraps arrays into {"items": [...]}
                    val text = body.string().trim()
                    val arr = if (text.startsWith("[")) JSONArray(text) else JSONObject(text).getJSONArray("items")
                    val list = ArrayList<FileItem>()
                    for (i in 0 until arr.length()) {
                        val o = arr.getJSONObject(i)
                        list.add(FileItem(o.optString("name"), o.optString("path"), o.optString("type") == "dir"))
                    }
                    list.sortedWith(compareBy<FileItem> { !it.isDir }.thenBy { it.name.lowercase() })
                }
            ).subscribe({ items -> bindFiles(items) }, {
                it.printStackTrace()
                showFilesError(it.message ?: it.javaClass.simpleName)
            })
        )
    }

    private fun showFilesError(message: String) {
        filesList.removeAllViews()
        val pad = (14 * resources.displayMetrics.density).toInt()
        filesList.addView(TextView(this).apply {
            text = "Couldn't load files: $message"
            setTextColor(Color.parseColor("#F85149"))
            textSize = 14f
            setPadding(pad, pad, pad, pad)
        })
    }

    private fun bindFiles(items: List<FileItem>) {
        filesList.removeAllViews()
        val inflater = LayoutInflater.from(this)
        val timeViews = HashMap<String, TextView>()
        items.take(20).forEach { f ->
            val row = inflater.inflate(R.layout.item_gh_file_row, filesList, false)
            row.findViewById<TextView>(R.id.ghFileName).text = f.name
            row.findViewById<ImageView>(R.id.ghFileIcon).setImageResource(
                if (f.isDir) R.drawable.gh_ic_folder else R.drawable.gh_ic_file
            )
            row.findViewById<View>(R.id.ghFileRoot).setOnClickListener { openClassic(RepoPagerMvp.CODE) }
            timeViews[f.path] = row.findViewById(R.id.ghFileTime)
            filesList.addView(row)
        }
        // last change time for the first entries
        disposables.add(
            Observable.fromIterable(items.take(12))
                .concatMap { f ->
                    svc().getCommits(owner, name, branch, f.path, 1)
                        .map { p ->
                            val c = p.items?.firstOrNull()
                            val date = c?.gitCommit?.author?.date ?: c?.gitCommit?.committer?.date
                            Pair(f.path, date?.time ?: 0L)
                        }
                        .onErrorResumeNext(Observable.empty<Pair<String, Long>>())
                }
                .subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe({ pair ->
                    if (pair.second > 0) timeViews[pair.first]?.text = ago(pair.second)
                }, { })
        )
    }

    private fun loadLatestCommit() {
        disposables.add(
            RxHelper.getObservable(svc().getCommits(owner, name, branch, 1)).subscribe({ p ->
                val c = p.items?.firstOrNull() ?: return@subscribe
                val who = c.author?.login ?: c.gitCommit?.author?.name ?: c.gitCommit?.committer?.name ?: ""
                val date = c.gitCommit?.author?.date ?: c.gitCommit?.committer?.date
                val head = SpannableStringBuilder(who)
                head.setSpan(android.text.style.StyleSpan(Typeface.BOLD), 0, head.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                if (date != null) {
                    head.append("  ")
                    val s = head.length
                    head.append(ago(date.time))
                    head.setSpan(ForegroundColorSpan(Color.parseColor("#9198A1")), s, head.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
                findViewById<TextView>(R.id.ghCommitHead).text = head
                findViewById<TextView>(R.id.ghCommitMsg).text =
                    c.gitCommit?.message?.lineSequence()?.firstOrNull() ?: ""
                Glide.with(this).load(c.author?.avatarUrl ?: repo?.owner?.avatarUrl).circleCrop()
                    .into(findViewById<ShapeableImageView>(R.id.ghCommitAvatar))
            }, { })
        )
    }

    private fun loadReadme() {
        val base = repo?.url ?: "https://api.github.com/repos/$owner/$name"
        disposables.add(
            RxHelper.getObservable(svc().getReadmeHtml("$base/readme?ref=$branch")).subscribe({ html ->
                val doc = """
                    <html><head><meta name="viewport" content="width=device-width, initial-scale=1">
                    <style>
                    body{background:#0D1117;color:#E6EDF3;font-family:sans-serif;font-size:15px;line-height:1.55;margin:0;padding:14px;word-wrap:break-word}
                    a{color:#4493F8} img{max-width:100%;height:auto}
                    h1,h2{border-bottom:1px solid #30363D;padding-bottom:.3em}
                    pre,code{background:#161B22;border-radius:6px;font-size:13px}
                    code{padding:.2em .4em} pre{padding:12px;overflow:auto} pre code{padding:0}
                    table{border-collapse:collapse;display:block;overflow:auto} td,th{border:1px solid #30363D;padding:6px 10px}
                    blockquote{color:#9198A1;border-left:4px solid #30363D;margin:0;padding-left:12px}
                    hr{border:0;border-top:1px solid #30363D}
                    </style></head><body>$html</body></html>
                """.trimIndent()
                readme.loadDataWithBaseURL("https://github.com/$owner/$name/raw/$branch/", doc, "text/html", "utf-8", null)
            }, {
                findViewById<View>(R.id.ghReadmeCard).visibility = View.GONE
            })
        )
    }

    private fun loadForkBanner() {
        val r = repo ?: return
        val pFull = parentFull ?: return
        val pBranch = parentBranch ?: return
        val pOwner = pFull.substringBefore("/")
        disposables.add(
            RxHelper.getObservable(
                svc().compare(owner, name, "$pOwner:$pBranch...$branch").map { body ->
                    val o = JSONObject(body.string())
                    Pair(o.optInt("ahead_by"), o.optInt("behind_by"))
                }
            ).subscribe({ (ahead, behind) ->
                val blue = Color.parseColor("#4493F8")
                val sb = SpannableStringBuilder("This branch is ")
                fun part(text: String) {
                    val s = sb.length
                    sb.append(text)
                    sb.setSpan(ForegroundColorSpan(blue), s, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
                when {
                    ahead == 0 && behind == 0 -> sb.append("up to date with ")
                    ahead > 0 && behind == 0 -> {
                        part("$ahead commit${if (ahead == 1) "" else "s"} ahead of")
                        sb.append(" ")
                    }
                    ahead == 0 -> {
                        part("$behind commit${if (behind == 1) "" else "s"} behind")
                        sb.append(" ")
                    }
                    else -> {
                        part("$ahead commit${if (ahead == 1) "" else "s"} ahead of")
                        sb.append(", ")
                        part("$behind commit${if (behind == 1) "" else "s"} behind")
                        sb.append(" ")
                    }
                }
                sb.append("$pFull:$pBranch.")
                findViewById<TextView>(R.id.ghForkText).text = sb
                findViewById<TextView>(R.id.ghSyncLabel).text = "Sync fork"
                findViewById<View>(R.id.ghForkBanner).visibility = View.VISIBLE
                if (r.fork) Unit
            }, { })
        )
    }

    private fun loadSideInfo() {
        // releases
        disposables.add(
            RxHelper.getObservable(svc().getReleases(owner, name, 1)).subscribe({ p ->
                val first = p.items?.firstOrNull()
                if (first == null) {
                    hasReleases = false
                    findViewById<TextView>(R.id.ghReleaseText).text = "No releases published"
                    findViewById<TextView>(R.id.ghReleaseLink).text = "Create a new release"
                } else {
                    hasReleases = true
                    val title = first.name?.takeIf { it.isNotBlank() } ?: first.tagName ?: ""
                    findViewById<TextView>(R.id.ghReleaseText).text = "$title  ·  Latest"
                    findViewById<TextView>(R.id.ghReleaseLink).text = "View all releases"
                }
            }, { findViewById<TextView>(R.id.ghReleaseText).text = "No releases published" })
        )
        // contributors
        disposables.add(
            RxHelper.getObservable(svc().getContributors(owner, name, 1)).subscribe({ p ->
                val users = p.items ?: emptyList()
                val row = findViewById<LinearLayout>(R.id.ghContribRow)
                row.removeAllViews()
                val size = (34 * resources.displayMetrics.density).toInt()
                users.take(9).forEach { u ->
                    val iv = ImageView(this)
                    val lp = LinearLayout.LayoutParams(size, size)
                    lp.marginEnd = (6 * resources.displayMetrics.density).toInt()
                    iv.layoutParams = lp
                    Glide.with(this).load(u.avatarUrl).circleCrop().into(iv)
                    row.addView(iv)
                }
                findViewById<TextView>(R.id.ghContribText).text =
                    if (users.isEmpty()) "No contributors" else "${users.size}${if (p.next > 0) "+" else ""} contributors"
            }, { findViewById<TextView>(R.id.ghContribText).text = "No contributors" })
        )
        // languages
        disposables.add(
            RxHelper.getObservable(
                svc().getLanguages(owner, name).map { body ->
                    val o = JSONObject(body.string())
                    val list = ArrayList<Pair<String, Long>>()
                    val keys = o.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        list.add(Pair(k, o.optLong(k)))
                    }
                    list.sortedByDescending { it.second }
                }
            ).subscribe({ langs -> bindLanguages(langs) }, { findViewById<View>(R.id.ghLangSection).visibility = View.GONE })
        )
    }

    private fun bindLanguages(langs: List<Pair<String, Long>>) {
        val section = findViewById<View>(R.id.ghLangSection)
        val total = langs.sumOf { it.second }.toDouble()
        if (langs.isEmpty() || total <= 0) {
            section.visibility = View.GONE
            return
        }
        val bar = findViewById<LinearLayout>(R.id.ghLangBar)
        val legend = findViewById<ChipGroup>(R.id.ghLangLegend)
        bar.removeAllViews()
        legend.removeAllViews()
        val top = langs.take(5)
        val other = langs.drop(5).sumOf { it.second }
        val entries = ArrayList<Triple<String, Double, Int>>()
        top.forEach { entries.add(Triple(it.first, it.second / total * 100, languageColor(it.first))) }
        if (other > 0) entries.add(Triple("Other", other / total * 100, Color.parseColor("#ededed")))
        val radius = 5 * resources.displayMetrics.density
        bar.clipToOutline = true
        bar.outlineProvider = object : android.view.ViewOutlineProvider() {
            override fun getOutline(view: View, outline: android.graphics.Outline) {
                outline.setRoundRect(0, 0, view.width, view.height, radius)
            }
        }
        entries.forEach { (lang, pct, color) ->
            val seg = View(this)
            seg.setBackgroundColor(color)
            bar.addView(seg, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, pct.toFloat().coerceAtLeast(0.5f)))
            val tv = TextView(this)
            val sb = SpannableStringBuilder(lang)
            sb.setSpan(android.text.style.StyleSpan(Typeface.BOLD), 0, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            sb.setSpan(ForegroundColorSpan(Color.parseColor("#E6EDF3")), 0, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            sb.append(" " + String.format("%.1f", pct) + "%")
            tv.text = sb
            tv.setTextColor(Color.parseColor("#9198A1"))
            tv.textSize = 13f
            val dot = androidx.core.content.ContextCompat.getDrawable(this, R.drawable.ic_circle_small)?.mutate()
            dot?.setTint(color)
            tv.setCompoundDrawablesRelativeWithIntrinsicBounds(dot, null, null, null)
            tv.compoundDrawablePadding = (6 * resources.displayMetrics.density).toInt()
            legend.addView(tv)
        }
        section.visibility = View.VISIBLE
    }

    private fun languageColor(language: String): Int {
        val hex = when (language) {
            "Kotlin" -> "#A97BFF"
            "Java" -> "#B07219"
            "JavaScript" -> "#F1E05A"
            "TypeScript" -> "#3178C6"
            "Python" -> "#3572A5"
            "C++" -> "#F34B7D"
            "C" -> "#555555"
            "C#" -> "#178600"
            "Go" -> "#00ADD8"
            "Rust" -> "#DEA584"
            "HTML" -> "#E34C26"
            "CSS" -> "#563D7C"
            "Shell" -> "#89E051"
            "Swift" -> "#F05138"
            "Dart" -> "#00B4AB"
            "PHP" -> "#4F5D95"
            "Ruby" -> "#701516"
            else -> null
        }
        if (hex != null) return Color.parseColor(hex)
        val h = (language.hashCode() and 0x7fffffff) % 360
        return Color.HSVToColor(floatArrayOf(h.toFloat(), 0.55f, 0.85f))
    }

    // ------------------------------------------------------------------ actions

    private fun bindStar() {
        starIcon.setImageResource(if (starred) R.drawable.gh_ic_star_filled else R.drawable.gh_ic_star)
        starIcon.setColorFilter(Color.parseColor(if (starred) "#E3B341" else "#C9D1D9"))
    }

    private fun bindWatch() {
        watchLabel.text = if (watching) "Watching" else "Watch"
    }

    private fun bindPin() {
        pinLabel.text = if (pinned) "Unpin" else "Pin"
    }

    private fun toggleStar() {
        val was = starred
        starred = !was
        bindStar()
        val call = if (was) svc().unstarRepo(owner, name) else svc().starRepo(owner, name)
        disposables.add(
            RxHelper.getObservable(call).subscribe({
                if (it.code() != 204) {
                    starred = was
                    bindStar()
                } else {
                    val r = repo
                    if (r != null) {
                        r.stargazersCount += if (was) -1 else 1
                        findViewById<TextView>(R.id.ghCountStars).text = styledCount(r.stargazersCount.toString(), " stars")
                    }
                }
            }, { starred = was; bindStar() })
        )
    }

    private fun toggleWatch() {
        val was = watching
        watching = !was
        bindWatch()
        val call = if (was) svc().unwatchRepo(owner, name) else svc().watchRepo(owner, name)
        disposables.add(
            RxHelper.getObservable(call).subscribe({
                if (it.code() !in 200..299) {
                    watching = was
                    bindWatch()
                }
            }, { watching = was; bindWatch() })
        )
    }

    private fun togglePin() {
        val r = repo ?: return
        disposables.add(
            RxHelper.getSingle(PinnedReposDao.pinUpin(r)).subscribe({
                disposables.add(
                    RxHelper.getSingle(PinnedReposDao.isPinned("$owner/$name"))
                        .subscribe({ p -> pinned = p; bindPin() }, { })
                )
            }, { })
        )
    }

    private fun confirmFork() {
        AlertDialog.Builder(this)
            .setTitle("Fork $name?")
            .setMessage("Create a fork of $owner/$name in your account.")
            .setPositiveButton("Fork") { _, _ -> doFork() }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun doFork() {
        toast("Forking…")
        disposables.add(
            RxHelper.getObservable(svc().forkRepo(owner, name)).subscribe({ forked ->
                toast("Forked")
                val o = forked.owner?.login
                val n = forked.name
                if (o != null && n != null) startActivity(RepoPagerActivity.createIntent(this, n, o))
            }, { toast("Couldn't fork the repository") })
        )
    }

    private fun showBranches(anchor: View) {
        disposables.add(
            RxHelper.getObservable(svc().getBranches(owner, name, 1)).subscribe({ p ->
                val names = (p.items ?: emptyList()).mapNotNull { it.name }
                if (names.isEmpty()) return@subscribe
                val m = PopupMenu(this, anchor)
                names.forEachIndexed { i, n -> m.menu.add(0, i, i, n) }
                m.setOnMenuItemClickListener {
                    branch = names[it.itemId]
                    loadBranchContent()
                    true
                }
                m.show()
            }, { toast("Couldn't load branches") })
        )
    }

    private fun showCodeMenu(anchor: View) {
        val m = PopupMenu(this, anchor)
        m.menu.add(0, 0, 0, "Open in browser")
        m.menu.add(0, 1, 1, "Copy HTTPS clone URL")
        m.menu.add(0, 2, 2, "Download ZIP")
        m.setOnMenuItemClickListener {
            when (it.itemId) {
                0 -> openWeb(canonicalUrl)
                1 -> copy("$canonicalUrl.git")
                2 -> openExternal("$canonicalUrl/archive/refs/heads/$branch.zip")
            }
            true
        }
        m.show()
    }

    private fun showFilesMenu(anchor: View) {
        val m = PopupMenu(this, anchor)
        listOf("Branches", "Tags", "Go to file", "Create new file", "Upload file")
            .forEachIndexed { i, title -> m.menu.add(0, i, i, title) }
        m.setOnMenuItemClickListener {
            val ref = Uri.encode(branch, "/")
            when (it.itemId) {
                0 -> showBranchList()
                1 -> openWeb("$canonicalUrl/tags")
                2 -> openWeb("$canonicalUrl/find/$ref")
                3 -> openWeb("$canonicalUrl/new/$ref")
                4 -> openWeb("$canonicalUrl/upload/$ref")
            }
            true
        }
        m.show()
    }

    private fun showBranchList() {
        disposables.add(
            RxHelper.getObservable(svc().getBranches(owner, name, 1)).subscribe({ p ->
                val names = (p.items ?: emptyList()).mapNotNull { it.name }.toTypedArray()
                if (names.isEmpty()) {
                    toast("No branches")
                    return@subscribe
                }
                val dialog = AlertDialog.Builder(this)
                    .setTitle("Branches")
                    .setSingleChoiceItems(names, names.indexOf(branch)) { d, i ->
                        branch = names[i]
                        loadBranchContent()
                        d.dismiss()
                    }
                    .setNegativeButton("Cancel", null)
                if (p.next > 0) dialog.setNeutralButton("All on GitHub") { _, _ -> openWeb("$canonicalUrl/branches/all") }
                dialog.show()
            }, { toast("Couldn't load branches") })
        )
    }

    private fun showRepoMenu(anchor: View) {
        val m = PopupMenu(this, anchor)
        m.menu.add(0, 0, 0, "Open in browser")
        m.menu.add(0, 1, 1, "Share")
        m.menu.add(0, 2, 2, "Copy link")
        m.menu.add(0, 3, 3, "Classic view")
        m.setOnMenuItemClickListener {
            when (it.itemId) {
                0 -> openWeb(canonicalUrl)
                1 -> startActivity(
                    Intent.createChooser(
                        Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, canonicalUrl),
                        "Share"
                    )
                )
                2 -> copy(canonicalUrl)
                3 -> openClassic(RepoPagerMvp.CODE)
            }
            true
        }
        m.show()
    }

    private fun showMoreTabs(anchor: View) {
        val m = PopupMenu(this, anchor)
        m.menu.add(0, 0, 0, "Projects")
        m.menu.add(0, 1, 1, "Actions")
        m.menu.add(0, 2, 2, "Insights")
        m.menu.add(0, 3, 3, "Settings")
        m.setOnMenuItemClickListener {
            when (it.itemId) {
                0 -> openClassic(RepoPagerMvp.PROJECTS)
                1 -> openWeb("$canonicalUrl/actions")
                2 -> openWeb("$canonicalUrl/pulse")
                3 -> openWeb("$canonicalUrl/settings")
            }
            true
        }
        m.show()
    }

    private fun showContributeMenu(anchor: View) {
        val pFull = parentFull ?: return
        val pBranch = parentBranch ?: "master"
        val m = PopupMenu(this, anchor)
        m.menu.add(0, 0, 0, "Open pull request")
        m.setOnMenuItemClickListener {
            openWeb("https://github.com/$pFull/compare/$pBranch...$owner:$branch")
            true
        }
        m.show()
    }

    private fun showSyncMenu(anchor: View) {
        val m = PopupMenu(this, anchor)
        m.menu.add(0, 0, 0, "Update branch")
        m.menu.add(0, 1, 1, "Open on GitHub")
        m.setOnMenuItemClickListener {
            if (it.itemId == 0) syncFork() else openWeb("$canonicalUrl/compare")
            true
        }
        m.show()
    }

    private fun syncFork() {
        toast("Syncing…")
        val body = HashMap<String, String>()
        body["branch"] = branch
        disposables.add(
            RxHelper.getObservable(svc().syncFork(owner, name, body)).subscribe({
                toast("Fork is up to date")
                loadBranchContent()
            }, { toast("Can't sync automatically, open it on GitHub") })
        )
    }

    // ------------------------------------------------------------------ helpers

    private fun openClassic(navType: Int) {
        startActivity(RepoPagerActivity.createIntent(this, name, owner, navType, -1, true))
    }

    private fun openWeb(url: String) {
        if (!ActivityHelper.startCustomTab(this, url)) openExternal(url)
    }

    private fun openExternal(url: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (e: Exception) {
            toast("No app to open the link")
        }
    }

    private fun copy(text: String) {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("url", text))
        toast("Copied")
    }

    private fun toast(text: String) = Toast.makeText(this, text, Toast.LENGTH_SHORT).show()

    private fun ago(millis: Long): String {
        val diff = (System.currentTimeMillis() - millis) / 1000
        return when {
            diff < 60 -> "just now"
            diff < 3600 -> plural(diff / 60, "minute")
            diff < 86400 -> plural(diff / 3600, "hour")
            diff < 86400 * 30 -> plural(diff / 86400, "day")
            diff < 86400 * 365 -> plural(diff / (86400 * 30), "month")
            else -> plural(diff / (86400 * 365), "year")
        }
    }

    private fun plural(n: Long, unit: String) = "$n $unit${if (n == 1L) "" else "s"} ago"
}
