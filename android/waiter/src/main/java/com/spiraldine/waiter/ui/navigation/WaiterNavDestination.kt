package com.spiraldine.waiter.ui.navigation

sealed class WaiterNavDestination(val route: String) {
    object Login : WaiterNavDestination("login")
    object Loading : WaiterNavDestination("loading")
    object BranchSelection : WaiterNavDestination("branch_selection")
    object Unauthorized : WaiterNavDestination("unauthorized")
    object Home : WaiterNavDestination("home")
}
