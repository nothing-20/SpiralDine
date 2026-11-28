package com.spiraldine.kitchen.ui.navigation

sealed interface KitchenNavDestination {
    data object Splash : KitchenNavDestination
    data object Login : KitchenNavDestination
    data object BranchSelection : KitchenNavDestination
    data class Unauthorized(val title: String, val message: String) : KitchenNavDestination
    data object Home : KitchenNavDestination
}
