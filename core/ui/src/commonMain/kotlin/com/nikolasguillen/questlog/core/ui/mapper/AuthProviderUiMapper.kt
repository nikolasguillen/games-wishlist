package com.nikolasguillen.questlog.core.ui.mapper

import com.nikolasguillen.questlog.core.model.AuthProvider
import com.nikolasguillen.questlog.core.ui.model.UiText
import com.nikolasguillen.questlog.core.ui.resources.Res
import com.nikolasguillen.questlog.core.ui.resources.sign_in_continue_with_google
import com.nikolasguillen.questlog.core.ui.resources.sign_in_with_apple

/** The provider's own wording for its sign-in button, shared by every screen that offers a sign-in. */
fun AuthProvider.toSignInLabelUiText(): UiText {
    val resId = when (this) {
        AuthProvider.GOOGLE -> Res.string.sign_in_continue_with_google
        AuthProvider.APPLE -> Res.string.sign_in_with_apple
    }
    return UiText.StringResource(resId)
}
