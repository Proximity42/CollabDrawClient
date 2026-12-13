package com.example.collabdraw.data.local

object BoardRole {
    const val OWNER = "owner"
    const val EDITOR = "editor"
    const val VIEWER = "viewer"
}

object BoardSyncState {
    const val SYNCED = "synced"
    const val PENDING = "pending"
    const val SYNCING = "syncing"
    const val ERROR = "error"
    const val LOCAL_ONLY = "local_only"
}

object PendingOperationState {
    const val PENDING = "pending"
    const val IN_FLIGHT = "in_flight"
    const val FAILED = "failed"
}

object OperationType {
    const val ADD_OBJECT = "add_object"
    const val UPDATE_OBJECT = "update_object"
    const val DELETE_OBJECT = "delete_object"
    const val CLEAR_BOARD = "clear_board"
}

object ThemeMode {
    const val SYSTEM = "system"
    const val LIGHT = "light"
    const val DARK = "dark"
}
