package it.uvd.app.ui.auth

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import it.uvd.app.auth.AuthChoice
import it.uvd.app.auth.Browser
import it.uvd.app.auth.Os
import it.uvd.app.auth.SITE_LOGIN_FILE
import it.uvd.app.auth.SiteLogin
import it.uvd.app.auth.knownIssue
import it.uvd.app.ui.*
import kotlinx.coroutines.flow.MutableStateFlow

private fun chevron(name: String, path: String) = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).addPath(
    pathData = addPathNodes(path), stroke = SolidColor(Color.Black), strokeLineWidth = 2f,
    strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round,
).build()

private val ChevronDown = chevron("chevron-down", "M6 9l6 6 6-6")
private val ChevronUp = chevron("chevron-up", "M6 15l6-6 6 6")

private fun fileName(path: String) = path.substringAfterLast('/').substringAfterLast('\\')

private fun fileLabel(path: String) = fileName(path).let { if (it == SITE_LOGIN_FILE) "Accesso fatto nell'app" else it }

private fun summary(choice: AuthChoice, detected: Browser?) = when (choice) {
    AuthChoice.None -> "Nessuno"
    is AuthChoice.FromBrowser -> "Browser: ${choice.browser.label}" + if (choice.browser == detected) ", rilevato" else ""
    is AuthChoice.CookiesFile -> if (fileName(choice.path) == SITE_LOGIN_FILE) fileLabel(choice.path) else "File: ${fileName(choice.path)}"
}

/** Collapsible "Accesso con account". Every change goes through [onChoice] at once; the caller persists it. */
@Composable
fun AccountSection(
    choice: AuthChoice, detected: Browser?, os: Os, onChoice: (AuthChoice) -> Unit, onPickFile: () -> Unit,
    modifier: Modifier = Modifier, sites: List<SiteLogin> = emptyList(), onLogin: (SiteLogin) -> Unit = {},
    // owned by the caller when they must survive a layout change (narrow/wide moves this composable)
    expandedState: MutableStateFlow<Boolean> = remember { MutableStateFlow(false) },
    sitesState: MutableStateFlow<Boolean> = remember { MutableStateFlow(false) },
) {
    val c = Uvd.colors
    val expanded by expandedState.collectAsState()
    var listOpen by remember { mutableStateOf(false) }
    val sitesOpen by sitesState.collectAsState()
    Panel(modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = Uvd.metrics.button).focusRing(UvdShapes.panel)
                .clickable(role = Role.Button) { expandedState.value = !expanded }
                .semantics { stateDescription = if (expanded) "aperto" else "chiuso" }
                .padding(horizontal = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(UvdIcons.Account, null, Modifier.size(18.dp), tint = c.mu)
            Text("Accesso con account · ${summary(choice, detected)}", Modifier.weight(1f), style = UvdType.body, color = c.tx)
            Icon(if (expanded) ChevronUp else ChevronDown, null, Modifier.size(18.dp), tint = c.mu)
        }
        if (!expanded) return@Panel
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                "Serve solo per video privati o che richiedono l'accesso, ad esempio su Instagram o X.",
                style = UvdType.secondary, color = c.mu,
            )
            val current = (choice as? AuthChoice.FromBrowser)?.browser
            val phone = os == Os.Android // no browser cookies on a phone: only a cookies.txt file
            if (phone) Text(
                "Sul telefono: premi «Accedi a un sito…» e fai l'accesso dentro l'app (YouTube non lo permette). In alternativa scegli un file cookies.txt salvato dal computer con l'estensione «Get cookies.txt LOCALLY».",
                style = UvdType.secondary, color = c.mu,
            ) else Option("Browser: " + (current?.label ?: "Nessuno"), Modifier.fillMaxWidth(), trailing = if (listOpen) ChevronUp else ChevronDown) {
                listOpen = !listOpen
            }
            if (listOpen && !phone) Column(Modifier.border(1.dp, c.bi, UvdShapes.control).onPreviewKeyEvent { e ->
                if (e.type == KeyEventType.KeyDown && e.key == Key.Escape) { listOpen = false; true } else false
            }) {
                Option("Nessuno", selected = choice == AuthChoice.None) { listOpen = false; onChoice(AuthChoice.None) }
                for (b in Browser.entries) Option(
                    b.label + if (b == detected) " · rilevato" else "", selected = current == b,
                ) { listOpen = false; onChoice(AuthChoice.FromBrowser(b)) }
            }
            if (sites.isNotEmpty()) {
                UvdButton("Accedi a un sito…", { sitesState.value = !sitesOpen }, icon = UvdIcons.Account)
                if (sitesOpen) Column(Modifier.border(1.dp, c.bi, UvdShapes.control)) {
                    for (site in sites) Option(site.name) { sitesState.value = false; onLogin(site) }
                }
            }
            UvdButton("Usa un file cookies.txt…", onPickFile, icon = UvdIcons.Folder)
            if (choice is AuthChoice.CookiesFile) Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(fileLabel(choice.path), Modifier.weight(1f, fill = false), style = UvdType.secondary, color = c.tx, maxLines = 1, overflow = TextOverflow.Ellipsis)
                UvdButton("Rimuovi", { onChoice(AuthChoice.None) }, icon = UvdIcons.Close)
            }
            if (choice is AuthChoice.CookiesFile) Text(
                if (fileName(choice.path) == SITE_LOGIN_FILE) "Fatto: i download usano l'accesso che hai fatto nell'app. «Rimuovi» lo cancella."
                else "Fatto. Per sicurezza cancella il file originale (per esempio dalla cartella Download): l'app ne tiene una copia privata.",
                style = UvdType.secondary, color = c.mu,
            )
            val warning = current?.let { knownIssue(it, os) }
            if (warning != null) Row(Modifier.live(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Top) {
                Icon(UvdIcons.Warning, null, Modifier.size(16.dp), tint = c.er)
                Text(warning, style = UvdType.secondary, color = c.er)
            }
        }
    }
}

@Composable
private fun Option(
    text: String, modifier: Modifier = Modifier, selected: Boolean = false, trailing: ImageVector? = null, onClick: () -> Unit,
) {
    val c = Uvd.colors
    Row(
        modifier.fillMaxWidth().heightIn(min = Uvd.metrics.button).focusRing(UvdShapes.control)
            .then(if (selected) Modifier.background(c.pc, UvdShapes.control) else Modifier)
            .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 12.dp)
            .semantics { contentDescription = text },
        horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, style = UvdType.body, color = c.tx)
        if (trailing != null) Icon(trailing, null, Modifier.size(16.dp), tint = c.mu)
        else if (selected) Icon(UvdIcons.Check, null, Modifier.size(16.dp), tint = c.ac)
    }
}
