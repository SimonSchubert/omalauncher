package dev.omalauncher.ui.store

import android.content.res.Resources
import dev.omalauncher.R
import dev.omalauncher.widgets.market.ShareError
import dev.omalauncher.widgets.market.ShareFault

internal fun ShareError.text(resources: Resources): String {
    val text =
        when (fault) {
            ShareFault.NotALink -> R.string.store_shared_not_link
            ShareFault.Damaged -> R.string.store_shared_damaged
            ShareFault.CutShort -> R.string.store_shared_cut_short
            ShareFault.TooBig -> R.string.store_shared_too_big
            ShareFault.NotText -> R.string.store_shared_not_text
            ShareFault.HostStatus -> R.string.store_share_host_status
            ShareFault.HostUnexpected -> R.string.store_share_host_unexpected
            ShareFault.HostUnreachable -> R.string.store_share_host_unreachable
            ShareFault.HostGone -> R.string.store_share_host_gone
        }
    return resources.getString(text, *args)
}
