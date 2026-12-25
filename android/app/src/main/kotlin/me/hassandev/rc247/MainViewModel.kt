package me.hassandev.rc247

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class Failure(val message: String, val code: String)

data class UiState(
    val computers: List<Computer> = emptyList(),
    val computer: Computer? = null,
    val pairing: Boolean = false,
    val remote: RemoteState? = null,
    val refreshing: Boolean = false,
    /** Why the last refresh failed. */
    val failure: Failure? = null,
    /** The folder being started, stopped or opened. */
    val busyPath: String? = null,
    val sheetPath: String? = null,
    val browsing: Boolean = false,
    val showHidden: Boolean = false,
    val folders: Folders? = null,
    /** A start that needs the folder trusted first. */
    val trustRequest: StartRequest? = null,
    /** The running folder whose Stop button was tapped, until that's confirmed. */
    val stopRequest: String? = null,
    val settings: Boolean = false,
    val message: String? = null,
    /** Set when a session is ready to open in the Claude app. */
    val opening: OpenClaude? = null,
)

/** [link] null just opens the app. */
data class OpenClaude(val link: String?)

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val store = ComputerStore(app)
    private val _state = MutableStateFlow(UiState())
    val state = _state.asStateFlow()

    private var refreshJob: Job? = null
    private var foldersJob: Job? = null

    init {
        val computers = store.load()
        val last = store.selectedHost
        _state.value = UiState(computers, computers.find { it.host == last } ?: computers.firstOrNull())
    }

    fun refresh() {
        val computer = _state.value.computer ?: return
        refreshJob?.cancel()
        _state.update { it.copy(refreshing = true) }
        refreshJob = viewModelScope.launch {
            try {
                val remote = Agent(computer).state()
                _state.update { it.copy(remote = remote, refreshing = false, failure = null) }
            } catch (e: AgentException) {
                _state.update { it.copy(refreshing = false, failure = Failure(e.message.orEmpty(), e.code)) }
            }
        }
    }

    fun select(computer: Computer) {
        store.selectedHost = computer.host
        foldersJob?.cancel()
        // Keeps `opening`: a session that is ready should still open after switching.
        _state.update {
            UiState(it.computers, computer, busyPath = null, opening = it.opening)
        }
        refresh()
    }

    fun showPairing(show: Boolean) = _state.update { it.copy(pairing = show) }

    fun pair(code: String) {
        val computer = parsePairingCode(code, anyHost = BuildConfig.DEBUG)
        if (computer == null) {
            say("That isn't an rc247 pairing code")
            return
        }
        // Pairing again replaces the old token.
        val computers = _state.value.computers.filter { it.host != computer.host } + computer
        store.save(computers)
        _state.update { it.copy(computers = computers) }
        select(computer)
    }

    fun unpair(computer: Computer) {
        val computers = _state.value.computers - computer
        store.save(computers)
        _state.update { it.copy(computers = computers) }
        val next = computers.firstOrNull()
        if (next != null) select(next) else _state.value = UiState()
    }

    fun start(request: StartRequest) = act(request.path, onUntrusted = request) { agent ->
        val link = agent.start(request)
        _state.update { it.copy(opening = OpenClaude(link)) }
    }

    fun newSession(path: String) = act(path) { agent ->
        val link = agent.newSessionLink(path)
        _state.update { it.copy(opening = OpenClaude(link)) }
    }

    fun askStop(path: String?) = _state.update { it.copy(stopRequest = path, sheetPath = null) }

    fun stop(path: String) {
        val name = _state.value.remote?.nameOf(path) ?: path
        act(path) {
            it.stop(path)
            say("Stopped $name")
        }
    }

    fun showSettings(show: Boolean) = _state.update { it.copy(settings = show) }

    fun forget(path: String) = act(path) { it.forget(path) }

    /** Runs one action at a time, then refreshes. */
    private fun act(path: String, onUntrusted: StartRequest? = null, action: suspend (Agent) -> Unit) {
        val computer = _state.value.computer ?: return
        if (_state.value.busyPath != null) return
        _state.update { it.copy(busyPath = path, sheetPath = null, trustRequest = null, stopRequest = null) }
        viewModelScope.launch {
            try {
                action(Agent(computer))
            } catch (e: CancellationException) {
                throw e
            } catch (e: AgentException) {
                if (e.code == Agent.UNTRUSTED && onUntrusted?.trust == false) {
                    // Only ask while its computer is still the one on screen.
                    if (_state.value.computer == computer) _state.update { it.copy(trustRequest = onUntrusted) }
                } else {
                    say(e.message.orEmpty())
                }
            } finally {
                _state.update { it.copy(busyPath = null) }
            }
            refresh()
        }
    }

    fun dismissTrust() = _state.update { it.copy(trustRequest = null) }

    fun showSheet(path: String?) = _state.update { it.copy(sheetPath = path) }

    fun browse(path: String) {
        val computer = _state.value.computer ?: return
        foldersJob?.cancel()
        _state.update { it.copy(browsing = true) }
        foldersJob = viewModelScope.launch {
            try {
                val folders = Agent(computer).folders(path, _state.value.showHidden)
                _state.update { it.copy(folders = folders) }
            } catch (e: AgentException) {
                say(e.message.orEmpty())
                if (_state.value.folders == null) closeBrowser()
            }
        }
    }

    fun toggleHidden() {
        _state.update { it.copy(showHidden = !it.showHidden) }
        _state.value.folders?.let { browse(it.path) }
    }

    /** Goes to the parent folder, or leaves the browser from the home folder. */
    fun browseUp() {
        val path = _state.value.folders?.path
        if (path == null || path == _state.value.remote?.home) closeBrowser() else browse(path.substringBeforeLast('/'))
    }

    fun closeBrowser() {
        foldersJob?.cancel()
        _state.update { it.copy(browsing = false, folders = null) }
    }

    fun opened() = _state.update { it.copy(opening = null) }

    fun say(message: String) = _state.update { it.copy(message = message) }

    fun messageShown() = _state.update { it.copy(message = null) }
}
