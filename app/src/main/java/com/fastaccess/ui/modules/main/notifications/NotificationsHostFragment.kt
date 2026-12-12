package com.fastaccess.ui.modules.main.notifications

import android.os.Bundle
import android.view.View
import com.fastaccess.R
import com.fastaccess.data.dao.FragmentPagerAdapterModel.Companion.buildForNotifications
import com.fastaccess.data.dao.GroupedNotificationModel
import com.fastaccess.helper.AppHelper
import com.fastaccess.ui.adapter.FragmentsPagerAdapter
import com.fastaccess.ui.base.BaseFragment
import com.fastaccess.ui.base.mvp.BaseMvp
import com.fastaccess.ui.base.mvp.presenter.BasePresenter
import com.fastaccess.ui.delegate.viewFind
import com.fastaccess.ui.modules.notification.all.AllNotificationsFragment
import com.fastaccess.ui.modules.notification.unread.UnreadNotificationsFragment
import com.fastaccess.ui.widgets.ViewPagerView
import com.google.android.material.tabs.TabLayout

/**
 * Notifications screen hosted inside the main screen (bottom navigation tab).
 */
class NotificationsHostFragment : BaseFragment<BaseMvp.FAView, BasePresenter<BaseMvp.FAView>>() {
    val tabs: TabLayout? by viewFind(R.id.tabs)
    val pager: ViewPagerView? by viewFind(R.id.pager)

    override fun fragmentLayout(): Int = R.layout.tabbed_viewpager

    override fun onFragmentCreated(view: View, savedInstanceState: Bundle?) {
        AppHelper.cancelNotification(requireContext())
        tabs!!.tabGravity = TabLayout.GRAVITY_FILL
        pager!!.adapter = FragmentsPagerAdapter(
            childFragmentManager,
            buildForNotifications(requireContext())
        )
        tabs!!.setupWithViewPager(pager)
    }

    override fun providePresenter(): BasePresenter<BaseMvp.FAView> = BasePresenter()

    fun onNotificationChanged(notification: GroupedNotificationModel, index: Int) {
        val p = pager ?: return
        val adapter = p.adapter ?: return
        if (index == 0) {
            (adapter.instantiateItem(p, 0) as? UnreadNotificationsFragment)
                ?.onNotifyNotificationChanged(notification)
        } else {
            (adapter.instantiateItem(p, 1) as? AllNotificationsFragment)
                ?.onNotifyNotificationChanged(notification)
        }
    }

    companion object {
        val TAG: String = NotificationsHostFragment::class.java.simpleName
    }
}
