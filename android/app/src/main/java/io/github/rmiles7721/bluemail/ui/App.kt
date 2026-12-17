package io.github.rmiles7721.bluemail.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.ui.NavDisplay

/** Navigation keys. */
data object ProfilesKey
data class EditProfileKey(val id: String?)
data class MailboxKey(val profileId: String)
data class ComposeKey(val draft: Draft)

@Composable
fun BlueMailApp(vm: AppViewModel = viewModel()) {
    val backStack = remember { mutableStateListOf<Any>(ProfilesKey) }
    val pop: () -> Unit = { if (backStack.size > 1) backStack.removeAt(backStack.lastIndex) }

    NavDisplay(
        backStack = backStack,
        onBack = { pop() },
        entryProvider = { key ->
            when (key) {
                is EditProfileKey -> NavEntry(key) {
                    ProfileEditScreen(vm, key.id, onDone = pop)
                }
                is MailboxKey -> NavEntry(key) {
                    MailboxScreen(
                        vm = vm,
                        profileId = key.profileId,
                        onBack = pop,
                        onEditProfile = { backStack.add(EditProfileKey(key.profileId)) },
                        onCompose = { backStack.add(ComposeKey(it)) },
                    )
                }
                is ComposeKey -> NavEntry(key) {
                    ComposeScreen(vm, key.draft, onDone = pop)
                }
                else -> NavEntry(key) {
                    ProfilesScreen(
                        vm = vm,
                        onOpen = { backStack.add(MailboxKey(it)) },
                        onAdd = { backStack.add(EditProfileKey(null)) },
                        onEdit = { backStack.add(EditProfileKey(it)) },
                    )
                }
            }
        },
    )
}
