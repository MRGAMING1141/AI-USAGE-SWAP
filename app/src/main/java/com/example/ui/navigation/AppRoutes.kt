package com.example.ui.navigation

object AppRoutes {
    const val SPLASH = "splash"
    const val ONBOARDING = "onboarding"
    const val CHAT = "chat"
    const val HISTORY = "history"
    const val PROVIDERS = "providers"
    const val ADD_PROVIDER = "add_provider"
    const val EDIT_PROVIDER = "edit_provider/{profileId}"
    const val MODEL_SELECTION = "model_selection"
    const val PROVIDER_STATUS = "provider_status"
    const val USAGE = "usage"
    const val SETTINGS = "settings"
    const val PRIVACY_SECURITY = "privacy_security"
    const val ABOUT = "about"

    fun editProvider(profileId: String): String = "edit_provider/$profileId"
}
