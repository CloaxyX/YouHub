package com.fastaccess.ui.modules.main.profile

import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.text.Editable
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextWatcher
import android.text.format.DateUtils
import android.text.style.StyleSpan
import android.text.style.UnderlineSpan
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.TextView
import androidx.fragment.app.Fragment
import com.bumptech.glide.Glide
import com.fastaccess.R
import com.fastaccess.data.entity.Repo
import com.fastaccess.data.entity.User
import com.fastaccess.data.entity.dao.LoginDao
import com.fastaccess.helper.ActivityHelper
import com.fastaccess.helper.PrefGetter
import com.fastaccess.helper.RxHelper
import com.fastaccess.provider.rest.RestProvider
import com.fastaccess.ui.modules.repos.RepoPagerActivity
import com.fastaccess.ui.modules.user.UserPagerActivity
import com.google.android.material.imageview.ShapeableImageView
import io.reactivex.Observable
import io.reactivex.android.schedulers.AndroidSchedulers
import io.reactivex.schedulers.Schedulers
import io.reactivex.disposables.CompositeDisposable

/**
 * Profile screen of the logged-in user, hosted inside the main screen.
 * Looks like the GitHub mobile profile: Overview / Repositories tabs.
 */
class ProfileHomeFragment : Fragment(R.layout.fragment_profile_home) {

    private val disposables = CompositeDisposable()
    private var login: String = ""
    private var allRepos: List<Repo> = emptyList()
    private val parents = HashMap<Long, String>()
    private val starred = HashMap<Long, Boolean>()
    private val starViews = HashMap<Long, TextView>()

    private var tab = 0
    private var query = ""
    private var typeFilter = 0 // 0 all, 1 public, 2 private, 3 sources, 4 forks
    private var langFilter: String? = null
    private var sortMode = 0 // 0 last updated, 1 name, 2 stars

    private lateinit var tabOverview: TextView
    private lateinit var tabRepos: View
    private lateinit var tabReposText: TextView
    private lateinit var reposCount: TextView
    private lateinit var tabMore: TextView
    private lateinit var avatar: ShapeableImageView
    private lateinit var nameView: TextView
    private lateinit var bioView: TextView
    private lateinit var btnStatus: View
    private lateinit var btnEdit: View
    private lateinit var followersRow: View
    private lateinit var followersText: TextView
    private lateinit var sectionOverview: View
    private lateinit var sectionRepos: View
    private lateinit var popularList: LinearLayout
    private lateinit var repoList: LinearLayout
    private lateinit var statusView: TextView
    private lateinit var filterType: TextView
    private lateinit var filterLang: TextView
    private lateinit var filterSort: TextView
    private lateinit var searchView: EditText

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        tabOverview = view.findViewById(R.id.ghTabOverview)
        tabRepos = view.findViewById(R.id.ghTabRepos)
        tabReposText = view.findViewById(R.id.ghTabReposText)
        reposCount = view.findViewById(R.id.ghReposCount)
        tabMore = view.findViewById(R.id.ghTabMore)
        avatar = view.findViewById(R.id.ghAvatar)
        nameView = view.findViewById(R.id.ghName)
        bioView = view.findViewById(R.id.ghBio)
        btnStatus = view.findViewById(R.id.ghBtnStatus)
        btnEdit = view.findViewById(R.id.ghBtnEdit)
        followersRow = view.findViewById(R.id.ghFollowersRow)
        followersText = view.findViewById(R.id.ghFollowersText)
        sectionOverview = view.findViewById(R.id.ghSectionOverview)
        sectionRepos = view.findViewById(R.id.ghSectionRepos)
        popularList = view.findViewById(R.id.ghPopularList)
        repoList = view.findViewById(R.id.ghRepoList)
        statusView = view.findViewById(R.id.ghStatus)
        filterType = view.findViewById(R.id.ghFilterType)
        filterLang = view.findViewById(R.id.ghFilterLang)
        filterSort = view.findViewById(R.id.ghFilterSort)
        searchView = view.findViewById(R.id.ghSearch)

        login = LoginDao.getUser().blockingGet().or().login ?: ""

        tabOverview.setOnClickListener { selectTab(0) }
        tabRepos.setOnClickListener { selectTab(1) }
        tabMore.setOnClickListener { showMoreMenu() }
        btnStatus.setOnClickListener { openWeb("https://github.com/$login") }
        btnEdit.setOnClickListener { openWeb("https://github.com/settings/profile") }
        view.findViewById<View>(R.id.ghBtnPins).setOnClickListener { openWeb("https://github.com/$login") }
        view.findViewById<View>(R.id.ghBtnNew).setOnClickListener { openWeb("https://github.com/new") }
        followersRow.setOnClickListener { openClassic(7) }
        filterType.setOnClickListener { showTypeMenu() }
        filterLang.setOnClickListener { showLangMenu() }
        filterSort.setOnClickListener { showSortMenu() }
        searchView.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                query = s?.toString()?.trim() ?: ""
                renderRepos()
            }
        })
        selectTab(0)
        nameView.text = login
        if (login.isEmpty()) {
            showStatus("Not signed in")
        } else {
            load()
        }
    }

    override fun onDestroyView() {
        disposables.clear()
        starViews.clear()
        super.onDestroyView()
    }

    // ---------------------------------------------------------------- loading

    private fun load() {
        val enterprise = PrefGetter.isEnterprise
        disposables.add(
            RxHelper.getObservable(RestProvider.getUserService(enterprise).getUser(login))
                .subscribe({ bindUser(it) }, { it.printStackTrace() })
        )
        showStatus("Loading…")
        loadRepos(1, ArrayList(), enterprise)
    }

    private fun loadRepos(page: Int, acc: MutableList<Repo>, enterprise: Boolean) {
        val params = hashMapOf("per_page" to "100", "sort" to "updated", "affiliation" to "owner")
        disposables.add(
            RxHelper.getObservable(RestProvider.getUserService(enterprise).getRepos(params, page))
                .subscribe({ p ->
                    acc.addAll(p.items ?: emptyList())
                    if (p.next > page && page < 5) {
                        loadRepos(p.next, acc, enterprise)
                    } else {
                        onReposLoaded(acc, enterprise)
                    }
                }, {
                    it.printStackTrace()
                    if (isAdded) showStatus("Couldn't load repositories\n" + (it.message ?: it.javaClass.simpleName))
                })
        )
    }

    private fun onReposLoaded(list: List<Repo>, enterprise: Boolean) {
        if (!isAdded || view == null) return
        allRepos = list
        showStatus(null)
        reposCount.text = list.size.toString()
        render()
        // parents of forks
        list.filter { it.fork }.forEach { r ->
            val owner = r.owner?.login ?: login
            val name = r.name ?: return@forEach
            disposables.add(
                RxHelper.getObservable(RestProvider.getRepoService(enterprise).getRepo(owner, name))
                    .subscribe({ full ->
                        val parent = full.parent?.fullName
                        if (parent != null) {
                            parents[r.id] = parent
                            if (isAdded && view != null) render()
                        }
                    }, { })
            )
        }
        // starring state (first 50 repos, one by one)
        val service = RestProvider.getRepoService(enterprise)
        disposables.add(
            Observable.fromIterable(list.take(50))
                .concatMap { r ->
                    val owner = r.owner?.login ?: login
                    service.checkStarring(owner, r.name ?: "")
                        .map { resp -> Pair(r.id, resp.code() == 204) }
                        .onErrorResumeNext(Observable.empty<Pair<Long, Boolean>>())
                }
                .subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe({ pair ->
                    starred[pair.first] = pair.second
                    starViews[pair.first]?.let { bindStar(it, pair.second) }
                }, { })
        )
    }

    private fun bindUser(u: User) {
        if (!isAdded || view == null) return
        val title = SpannableStringBuilder(u.login ?: login)
        nameView.text = title
        Glide.with(this).load(u.avatarUrl).circleCrop().into(avatar)
        val bio = u.bio
        if (!bio.isNullOrBlank()) {
            bioView.text = bio
            bioView.visibility = View.VISIBLE
        }
        val sb = SpannableStringBuilder()
        sb.append(u.followers.toString())
        sb.setSpan(StyleSpan(Typeface.BOLD), 0, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        sb.setSpan(android.text.style.ForegroundColorSpan(Color.parseColor("#E6EDF3")), 0, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        sb.append(if (u.followers == 1L) " follower · " else " followers · ")
        val start = sb.length
        sb.append(u.following.toString())
        sb.setSpan(StyleSpan(Typeface.BOLD), start, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        sb.setSpan(android.text.style.ForegroundColorSpan(Color.parseColor("#E6EDF3")), start, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        sb.append(" following")
        followersText.text = sb
        if (allRepos.isEmpty()) reposCount.text = u.publicRepos.toString()
    }

    // ---------------------------------------------------------------- UI state

    private fun selectTab(index: Int) {
        tab = index
        val selectedBg = R.drawable.bg_gh_tab_selected
        if (index == 0) {
            tabOverview.setBackgroundResource(selectedBg)
            tabOverview.setTypeface(null, Typeface.BOLD)
            tabRepos.background = null
            tabReposText.setTypeface(null, Typeface.NORMAL)
            sectionOverview.visibility = View.VISIBLE
            sectionRepos.visibility = View.GONE
        } else {
            tabOverview.background = null
            tabOverview.setTypeface(null, Typeface.NORMAL)
            tabRepos.setBackgroundResource(selectedBg)
            tabReposText.setTypeface(null, Typeface.BOLD)
            sectionOverview.visibility = View.GONE
            sectionRepos.visibility = View.VISIBLE
        }
    }

    private fun showStatus(text: String?) {
        if (text == null) {
            statusView.visibility = View.GONE
        } else {
            statusView.text = text
            statusView.visibility = View.VISIBLE
        }
    }

    private fun render() {
        renderPopular()
        renderRepos()
    }

    private fun renderPopular() {
        popularList.removeAllViews()
        val top = allRepos.sortedByDescending { it.stargazersCount }.take(6)
        val inflater = LayoutInflater.from(requireContext())
        top.forEach { r ->
            val card = inflater.inflate(R.layout.item_gh_repo_card, popularList, false)
            card.findViewById<TextView>(R.id.ghRepoName).text = r.name
            card.findViewById<TextView>(R.id.ghRepoVisibility).text = if (r.privateX) "Private" else "Public"
            bindForked(card.findViewById(R.id.ghRepoForked), r)
            val desc = card.findViewById<TextView>(R.id.ghRepoDesc)
            if (!r.description.isNullOrBlank()) {
                desc.text = r.description
                desc.visibility = View.VISIBLE
            }
            val stars = card.findViewById<TextView>(R.id.ghRepoStars)
            val starIcon = card.findViewById<View>(R.id.ghRepoStarIcon)
            if (r.stargazersCount > 0) {
                stars.text = r.stargazersCount.toString()
            } else {
                stars.visibility = View.GONE
                starIcon.visibility = View.GONE
            }
            bindLanguage(card.findViewById(R.id.ghRepoLang), r.language)
            card.setOnClickListener { openRepo(r) }
            popularList.addView(card)
        }
        if (top.isEmpty() && allRepos.isEmpty()) return
    }

    private fun renderRepos() {
        if (!::repoList.isInitialized) return
        repoList.removeAllViews()
        starViews.clear()
        val list = filtered()
        val inflater = LayoutInflater.from(requireContext())
        list.forEach { r ->
            val row = inflater.inflate(R.layout.item_gh_repo_row, repoList, false)
            row.findViewById<TextView>(R.id.ghRepoName).text = r.name
            row.findViewById<TextView>(R.id.ghRepoVisibility).text = if (r.privateX) "Private" else "Public"
            bindForked(row.findViewById(R.id.ghRepoForked), r)
            val desc = row.findViewById<TextView>(R.id.ghRepoDesc)
            if (!r.description.isNullOrBlank()) {
                desc.text = r.description
                desc.visibility = View.VISIBLE
            }
            bindLanguage(row.findViewById(R.id.ghRepoLang), r.language)
            val license = row.findViewById<TextView>(R.id.ghRepoLicense)
            val licenseName = r.license?.name
            if (!licenseName.isNullOrBlank()) {
                license.text = licenseName
                license.visibility = View.VISIBLE
            }
            val time = (r.pushedAt ?: r.updatedAt)?.time
            row.findViewById<TextView>(R.id.ghRepoUpdated).text =
                if (time != null) "Updated " + DateUtils.getRelativeTimeSpanString(
                    time, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS
                ).toString().lowercase() else ""
            val starButton = row.findViewById<TextView>(R.id.ghRepoStar)
            starViews[r.id] = starButton
            bindStar(starButton, starred[r.id] == true)
            starButton.setOnClickListener { toggleStar(r, starButton) }
            row.findViewById<View>(R.id.ghRowRoot).setOnClickListener { openRepo(r) }
            repoList.addView(row)
        }
        filterType.text = listOf("Type", "Public", "Private", "Sources", "Forks")[typeFilter]
        filterLang.text = langFilter ?: "Language"
        filterSort.text = listOf("Last updated", "Name", "Stars")[sortMode]
    }

    private fun filtered(): List<Repo> {
        var l: List<Repo> = allRepos
        if (query.isNotEmpty()) {
            l = l.filter {
                (it.name ?: "").contains(query, true) || (it.description ?: "").contains(query, true)
            }
        }
        l = when (typeFilter) {
            1 -> l.filter { !it.privateX }
            2 -> l.filter { it.privateX }
            3 -> l.filter { !it.fork }
            4 -> l.filter { it.fork }
            else -> l
        }
        langFilter?.let { lang -> l = l.filter { it.language == lang } }
        return when (sortMode) {
            1 -> l.sortedBy { (it.name ?: "").lowercase() }
            2 -> l.sortedByDescending { it.stargazersCount }
            else -> l.sortedByDescending { (it.pushedAt ?: it.updatedAt)?.time ?: 0L }
        }
    }

    private fun bindForked(tv: TextView, r: Repo) {
        val parent = parents[r.id]
        if (r.fork && parent != null) {
            val s = SpannableStringBuilder("Forked from $parent")
            s.setSpan(UnderlineSpan(), 12, s.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            tv.text = s
            tv.visibility = View.VISIBLE
        } else {
            tv.visibility = View.GONE
        }
    }

    private fun bindLanguage(tv: TextView, language: String?) {
        if (language.isNullOrBlank()) {
            tv.visibility = View.GONE
            return
        }
        tv.text = language
        tv.visibility = View.VISIBLE
        val d = tv.compoundDrawablesRelative[0]?.mutate()
        d?.setTint(languageColor(language))
        tv.setCompoundDrawablesRelativeWithIntrinsicBounds(d, null, null, null)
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

    // ---------------------------------------------------------------- star

    private fun bindStar(tv: TextView, isStarred: Boolean) {
        tv.text = if (isStarred) "Starred" else "Star"
        tv.setCompoundDrawablesRelativeWithIntrinsicBounds(
            if (isStarred) R.drawable.ic_star_filled else R.drawable.ic_star, 0, 0, 0
        )
        tv.compoundDrawablesRelative[0]?.mutate()?.setTint(
            if (isStarred) Color.parseColor("#E3B341") else Color.parseColor("#C9D1D9")
        )
    }

    private fun toggleStar(r: Repo, button: TextView) {
        val owner = r.owner?.login ?: login
        val name = r.name ?: return
        val enterprise = PrefGetter.isEnterprise
        val service = RestProvider.getRepoService(enterprise)
        val wasStarred = starred[r.id] == true
        // optimistic update
        starred[r.id] = !wasStarred
        bindStar(button, !wasStarred)
        val call = if (wasStarred) service.unstarRepo(owner, name) else service.starRepo(owner, name)
        disposables.add(
            RxHelper.getObservable(call).subscribe({ resp ->
                if (resp.code() != 204) {
                    starred[r.id] = wasStarred
                    if (isAdded) bindStar(button, wasStarred)
                }
            }, {
                starred[r.id] = wasStarred
                if (isAdded) bindStar(button, wasStarred)
            })
        )
    }

    // ---------------------------------------------------------------- menus

    private fun showTypeMenu() {
        val m = PopupMenu(requireContext(), filterType)
        listOf("All", "Public", "Private", "Sources", "Forks").forEachIndexed { i, t -> m.menu.add(0, i, i, t) }
        m.setOnMenuItemClickListener { typeFilter = it.itemId; renderRepos(); true }
        m.show()
    }

    private fun showLangMenu() {
        val m = PopupMenu(requireContext(), filterLang)
        m.menu.add(0, 0, 0, "All languages")
        val langs = allRepos.mapNotNull { it.language }.distinct().sorted()
        langs.forEachIndexed { i, t -> m.menu.add(0, i + 1, i + 1, t) }
        m.setOnMenuItemClickListener {
            langFilter = if (it.itemId == 0) null else langs[it.itemId - 1]
            renderRepos()
            true
        }
        m.show()
    }

    private fun showSortMenu() {
        val m = PopupMenu(requireContext(), filterSort)
        listOf("Last updated", "Name", "Stars").forEachIndexed { i, t -> m.menu.add(0, i, i, t) }
        m.setOnMenuItemClickListener { sortMode = it.itemId; renderRepos(); true }
        m.show()
    }

    private fun showMoreMenu() {
        val m = PopupMenu(requireContext(), tabMore)
        m.menu.add(0, 4, 0, "Stars")
        m.menu.add(0, 6, 1, "Gists")
        m.menu.add(0, 5, 2, "Packages")
        m.menu.add(0, 7, 3, "Followers")
        m.menu.add(0, 8, 4, "Following")
        m.menu.add(0, -1, 5, "Full profile")
        m.setOnMenuItemClickListener { openClassic(it.itemId); true }
        m.show()
    }

    // ---------------------------------------------------------------- navigation

    private fun openClassic(index: Int) {
        if (login.isEmpty()) return
        UserPagerActivity.startActivity(requireContext(), login, false, PrefGetter.isEnterprise, index)
    }

    private fun openRepo(r: Repo) {
        val owner = r.owner?.login ?: login
        val name = r.name ?: return
        startActivity(RepoPagerActivity.createIntent(requireContext(), name, owner))
    }

    private fun openWeb(url: String) {
        if (!ActivityHelper.startCustomTab(requireContext(), url)) {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        }
    }

    companion object {
        val TAG: String = ProfileHomeFragment::class.java.simpleName
    }
}
