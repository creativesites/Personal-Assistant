package app.zuri.android.feature.documents

import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.Business
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.zuri.android.core.ui.components.DetailTopBar
import app.zuri.android.core.ui.theme.Zuri
import app.zuri.android.core.ui.universe.GhostButton
import app.zuri.android.core.ui.universe.LaunchButton
import app.zuri.android.core.ui.universe.LoadingOrb
import app.zuri.android.core.ui.universe.UChip
import app.zuri.android.core.ui.universe.deepCard
import app.zuri.android.core.ui.universe.glass
import app.zuri.android.core.ui.universe.rise
import app.zuri.android.core.ui.universe.tiltClickable
import app.zuri.android.domain.documents.CompanyProfile
import app.zuri.android.domain.documents.Documents
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@HiltViewModel
class CompaniesViewModel @Inject constructor(private val docs: Documents) : ViewModel() {
    val companies = MutableStateFlow<List<CompanyProfile>?>(null)
    val logos = mutableStateMapOf<String, ImageBitmap>()
    val busy = MutableStateFlow(false)
    val problem = MutableStateFlow<String?>(null)

    fun load() = viewModelScope.launch {
        companies.value = docs.companies()
        companies.value.orEmpty().forEach { c -> c.id?.takeIf { c.logoUrl != null && it !in logos }?.let { id ->
            launch { docs.logo(id)?.let { b -> withContext(Dispatchers.Default) { BitmapFactory.decodeByteArray(b, 0, b.size) }?.let { logos[id] = it.asImageBitmap() } } }
        } }
    }

    /** Saves the company, then its new logo if one was picked; [done] gets the saved company. */
    fun save(c: CompanyProfile, logo: Pair<ByteArray, String>?, done: (CompanyProfile?) -> Unit) = viewModelScope.launch {
        busy.value = true; problem.value = null
        val r = docs.saveCompany(c)
        val saved = r.getOrNull()
        if (saved?.id != null && logo != null) docs.uploadLogo(saved.id!!, logo.first, logo.second)
        busy.value = false
        problem.value = r.exceptionOrNull()?.message
        if (saved != null) { logos.remove(saved.id); load() }
        done(saved)
    }

    fun makeDefault(id: String) = viewModelScope.launch { docs.setDefaultCompany(id); load() }
    fun delete(id: String) = viewModelScope.launch { problem.value = docs.deleteCompany(id); load() }
}

/** Your business details: every company you invoice as, with its logo, contacts, bank and mobile money. */
@Composable
fun CompaniesRoute(onBack: () -> Unit, vm: CompaniesViewModel = hiltViewModel()) {
    val list by vm.companies.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val problem by vm.problem.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { vm.load() }
    val u = Zuri.universe
    var editing by remember { mutableStateOf<CompanyProfile?>(null) }
    Column(Modifier.fillMaxSize()) {
        DetailTopBar(stringResource(R.string.co_title), onBack, subtitle = stringResource(R.string.co_subtitle))
        Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState())) {
            problem?.let { Text(it, color = u.ember, modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp)) }
            when (val l = list) {
                null -> LoadingOrb(stringResource(R.string.docs_loading))
                else -> {
                    if (l.isEmpty()) Text(stringResource(R.string.co_none), color = u.inkSoft, modifier = Modifier.padding(20.dp))
                    l.forEachIndexed { i, c ->
                        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 5.dp).rise(i).deepCard(RoundedCornerShape(24.dp)).tiltClickable { editing = c }.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Logo(vm.logos[c.id], 56)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(c.companyName.ifBlank { c.name }, style = MaterialTheme.typography.titleMedium, color = u.ink)
                                Text(listOf(c.phone, c.email).filter { it.isNotBlank() }.joinToString(" · ").ifBlank { c.address }, style = MaterialTheme.typography.labelMedium, color = u.inkSoft, maxLines = 1)
                                Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    if (c.isDefault) UChip(stringResource(R.string.co_default), u.aurora)
                                    else Text(stringResource(R.string.co_make_default), color = u.ion, style = MaterialTheme.typography.labelMedium, modifier = Modifier.tiltClickable { c.id?.let(vm::makeDefault) })
                                }
                            }
                        }
                    }
                    LaunchButton(stringResource(R.string.co_add), { editing = CompanyProfile() }, Modifier.fillMaxWidth().padding(16.dp), height = 50.dp)
                }
            }
        }
    }
    editing?.let { c ->
        CompanySheet(c, vm.logos[c.id], busy, { editing = null }, onDelete = c.id?.takeIf { !c.isDefault }?.let { id -> { vm.delete(id); editing = null } }) { edited, logo ->
            vm.save(edited, logo) { saved -> if (saved != null) editing = null }
        }
    }
}

@Composable
internal fun Logo(img: ImageBitmap?, sizeDp: Int) {
    val u = Zuri.universe
    Box(Modifier.size(sizeDp.dp).glass(RoundedCornerShape(16.dp)), contentAlignment = Alignment.Center) {
        if (img != null) Image(img, null, Modifier.size((sizeDp - 8).dp).clip(RoundedCornerShape(12.dp)), contentScale = ContentScale.Fit)
        else Icon(Icons.Rounded.Business, null, tint = u.inkMuted)
    }
}

/** A company's full details and logo; used from Business details and from the document editor. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CompanySheet(
    start: CompanyProfile, logo: ImageBitmap?, busy: Boolean, onDismiss: () -> Unit, onDelete: (() -> Unit)? = null,
    onSave: (CompanyProfile, Pair<ByteArray, String>?) -> Unit,
) {
    val u = Zuri.universe
    val ctx = LocalContext.current
    var c by remember { mutableStateOf(start) }
    var picked by remember { mutableStateOf<Pair<ByteArray, String>?>(null) }
    var preview by remember { mutableStateOf(logo) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
        uri ?: return@rememberLauncherForActivityResult
        val mime = ctx.contentResolver.getType(uri) ?: "image/png"
        ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() }?.takeIf { it.size < 5_000_000 }?.let { b ->
            picked = b to mime
            BitmapFactory.decodeByteArray(b, 0, b.size)?.let { preview = it.asImageBitmap() }
        }
    }
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = u.cardBottom) {
        Column(Modifier.padding(horizontal = 20.dp).verticalScroll(rememberScrollState())) {
            Text(stringResource(if (start.id == null) R.string.co_new else R.string.co_edit), style = MaterialTheme.typography.titleLarge, color = u.ink)
            Row(Modifier.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Logo(preview, 72)
                Spacer(Modifier.width(12.dp))
                Row(Modifier.glass(RoundedCornerShape(16.dp)).tiltClickable { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.AddPhotoAlternate, null, tint = u.ion); Spacer(Modifier.width(6.dp)); Text(stringResource(R.string.co_logo), color = u.ink)
                }
            }
            Group(stringResource(R.string.co_g_company))
            F(c.companyName, R.string.co_f_company) { c = c.copy(companyName = it) }
            F(c.name, R.string.co_f_label) { c = c.copy(name = it) }
            F(c.tagline, R.string.co_f_tagline) { c = c.copy(tagline = it) }
            Group(stringResource(R.string.co_g_contact))
            F(c.phone, R.string.co_f_phone) { c = c.copy(phone = it) }
            F(c.email, R.string.co_f_email) { c = c.copy(email = it) }
            F(c.website, R.string.co_f_website) { c = c.copy(website = it) }
            F(c.address, R.string.co_f_address) { c = c.copy(address = it) }
            F(c.taxId, R.string.co_f_tpin) { c = c.copy(taxId = it) }
            F(c.registrationNumber, R.string.co_f_reg) { c = c.copy(registrationNumber = it) }
            Group(stringResource(R.string.co_g_pay))
            F(c.bankName, R.string.co_f_bank) { c = c.copy(bankName = it) }
            F(c.accountName, R.string.co_f_acc_name) { c = c.copy(accountName = it) }
            F(c.accountNumber, R.string.co_f_acc_no) { c = c.copy(accountNumber = it) }
            F(c.branchCode, R.string.co_f_branch) { c = c.copy(branchCode = it) }
            F(c.momoProvider, R.string.co_f_momo) { c = c.copy(momoProvider = it) }
            F(c.momoNumber, R.string.co_f_momo_no) { c = c.copy(momoNumber = it) }
            F(c.paymentInstructions, R.string.co_f_pay_note) { c = c.copy(paymentInstructions = it) }
            Group(stringResource(R.string.co_g_defaults))
            F(c.currency, R.string.co_f_currency) { c = c.copy(currency = it.uppercase().take(3)) }
            F(if (c.taxRate == 0.0) "" else qty(c.taxRate), R.string.co_f_tax, number = true) { c = c.copy(taxRate = it.toDoubleOrNull()?.coerceIn(0.0, 100.0) ?: 0.0) }
            F(c.terms, R.string.co_f_terms) { c = c.copy(terms = it) }
            F(c.footer, R.string.co_f_footer) { c = c.copy(footer = it) }
            LaunchButton(stringResource(R.string.co_save), { onSave(c, picked) }, Modifier.fillMaxWidth().padding(top = 14.dp), enabled = c.companyName.isNotBlank() || c.name.isNotBlank(), loading = busy, height = 50.dp)
            if (onDelete != null) TextButton(onClick = onDelete) { Text(stringResource(R.string.co_delete), color = u.ember) }
            Spacer(Modifier.height(28.dp))
        }
    }
}

@Composable
private fun Group(t: String) = Text(t.uppercase(), style = MaterialTheme.typography.labelMedium, color = Zuri.universe.inkMuted, modifier = Modifier.padding(top = 14.dp, bottom = 2.dp))

@Composable
private fun F(value: String, label: Int, number: Boolean = false, onChange: (String) -> Unit) {
    OutlinedTextField(value, onChange, Modifier.fillMaxWidth().padding(vertical = 3.dp), label = { Text(stringResource(label)) }, singleLine = true, shape = RoundedCornerShape(14.dp),
        keyboardOptions = if (number) KeyboardOptions(keyboardType = KeyboardType.Decimal) else KeyboardOptions.Default)
}
