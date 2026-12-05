package com.lastwave.app.ui.support

import androidx.annotation.StringRes
import com.lastwave.app.R

internal object SupportLinks {
    const val GITHUB_REPO_URL = "https://github.com/Clash-Projects/LastWave-Native"
    const val BUY_ME_A_CHAI_URL = "https://buymeachai.ezee.li/ajisth69"
    const val BUY_ME_A_COFFEE_URL = "https://buymeacoffee.com/ajisth"

    data class CryptoNetwork(@param:StringRes val network: Int, val address: String)

    val usdtNetworks = listOf(
        CryptoNetwork(R.string.support_network_aptos, "0x947f91b5a08eda2172add41c7448e0000fd2a2dc3f979eb840c2493f10b86093"),
        CryptoNetwork(R.string.support_network_bep20, "0x16b1ea420bd4362608401aabebb5933dfeb6b767"),
        CryptoNetwork(R.string.support_network_trc20, "TGFu9UZsw8pmrYh5AdTJqRKYyfLRzvswEn"),
        CryptoNetwork(R.string.support_network_solana, "89R5EicDiVtyycuATCaEwKcxBrrWKPhfkA2dsy2v8YKz"),
        CryptoNetwork(R.string.support_network_ton, "UQCRUp-Q-yX1DIW5JgJh6HpEw7sSJYilQC5I32oxtbfRWbG3"),
    )
}
