package com.orderpackager.ui.screen

import android.content.Context
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.orderpackager.R
import com.orderpackager.data.db.entity.OrderPosition
import com.orderpackager.data.db.entity.PackingOrder
import com.orderpackager.repository.AppRepository
import com.orderpackager.utils.ShareHelper
import com.orderpackager.utils.PrintHelper
import com.orderpackager.utils.BoxNumberGenerator
import com.orderpackager.utils.BatchNumber
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

// ─── ViewModel ────────────────────────────────────────────────────────────────
data class CompletionState(
    val order: PackingOrder? = null,
    val positions: List<OrderPosition> = emptyList(),
    val tareText: String = "0",
    val boxL: String = "",
    val boxW: String = "",
    val boxH: String = "",
    val batchNumber: String = "",
    val previousBatchNumber: String = "",
    val isLoading: Boolean = true,
    val isSaved: Boolean = false
) {
    val tareKg: Float? get() = tareText.replace(',', '.').toFloatOrNull()?.takeIf { it.isFinite() && it >= 0f }
    val validDimensions: Boolean
        get() = listOf(boxL, boxW, boxH).all { (it.toIntOrNull() ?: 0) > 0 }
    val totalWeight: Float get() = (positions.sumOf { it.weightKg.toDouble() } + (tareKg ?: 0f)).toFloat()
}

class OrderCompletionViewModel(
    private val repo: AppRepository,
    private val orderId: Long,
    private val prefs: android.content.SharedPreferences
) : ViewModel() {

    private val _state = MutableStateFlow(CompletionState())
    val state: StateFlow<CompletionState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            val order = repo.getOrderById(orderId)
            val defL  = prefs.getString("box_l", "70") ?: "70"
            val defW  = prefs.getString("box_w", "50") ?: "50"
            val defH  = prefs.getString("box_h", "45") ?: "45"
            _state.update { it.copy(
                order     = order,
                tareText = prefs.getFloat("order_tare_kg_$orderId", prefs.getFloat("box_tare_kg", 0f)).toString(),
                boxL      = if (order != null && order.boxLength > 0) order.boxLength.toInt().toString() else defL,
                boxW      = if (order != null && order.boxWidth  > 0) order.boxWidth.toInt().toString()  else defW,
                boxH      = if (order != null && order.boxHeight > 0) order.boxHeight.toInt().toString() else defH,
                batchNumber = BatchNumber.digits(order?.batchNumber.orEmpty()),
                previousBatchNumber = prefs.getString("last_batch_number", "").orEmpty(),

            )}
            repo.getPositionsForOrder(orderId).collect { positions ->
                _state.update { it.copy(positions = positions, isLoading = false) }
            }
        }
    }

    fun setTare(value: String) = _state.update { it.copy(tareText = value) }
    fun setBoxL(value: String) = _state.update { it.copy(boxL = value) }
    fun setBoxW(value: String) = _state.update { it.copy(boxW = value) }
    fun setBoxH(value: String) = _state.update { it.copy(boxH = value) }

    fun setBatchNumber(v: String) = _state.update { it.copy(batchNumber = BatchNumber.digits(v)) }

    suspend fun deletePosition(pos: OrderPosition) = repo.deletePosition(pos)

    suspend fun saveOrder() {
        val s = _state.value
        val order = s.order ?: return
        val updatedOrder = order.withCurrentBox(s)
        repo.updateOrder(updatedOrder.copy(isCompleted = true))
        prefs.edit().putString("last_batch_number", updatedOrder.batchNumber)
            .putFloat("order_tare_kg_$orderId", checkNotNull(s.tareKg)).apply()
        _state.update { it.copy(order = updatedOrder.copy(isCompleted = true), isSaved = true) }
    }

    fun orderForReport(): PackingOrder? {
        val s = _state.value
        val order = s.order?.withCurrentBox(s) ?: return null
        val prepared = when {
            order.boxNumber.isBlank() -> order.copy(boxNumber = BoxNumberGenerator.generate())
            !order.boxNumber.endsWith("B") -> order.copy(boxNumber = "${order.boxNumber}B")
            else -> order
        }
        if (prepared != s.order) {
            _state.update { it.copy(order = prepared) }
        }
        return prepared
    }
    private fun PackingOrder.withCurrentBox(s: CompletionState): PackingOrder =
        copy(
            boxLength = s.boxL.toFloatOrNull() ?: 0f,
            boxWidth  = s.boxW.toFloatOrNull() ?: 0f,
            boxHeight = s.boxH.toFloatOrNull() ?: 0f,
            batchNumber = BatchNumber.format(s.batchNumber)
        )
}

// ─── Screen ───────────────────────────────────────────────────────────────────
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OrderCompletionScreen(
    repo: AppRepository,
    orderId: Long,
    printSummaryLabel: Boolean,
    onDone: () -> Unit
) {
    val context = LocalContext.current
    val prefs   = remember { context.getSharedPreferences("packager_prefs", Context.MODE_PRIVATE) }
    val vm: OrderCompletionViewModel = viewModel(factory = object : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(c: Class<T>) =
            OrderCompletionViewModel(repo, orderId, prefs) as T
    })

    val state by vm.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    var deleteTarget by remember { mutableStateOf<OrderPosition?>(null) }
    var isFinishing by remember { mutableStateOf(false) }
    var shouldPrintSummaryLabel by remember(printSummaryLabel) {
        mutableStateOf(printSummaryLabel)
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(stringResource(R.string.completion_title), fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimary)
                        Text(state.order?.clientLastName ?: "", fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.8f))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(MaterialTheme.colorScheme.primary)
            )
        },
        bottomBar = {
            Column(
                Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        stringResource(R.string.print_summary_label),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f)
                    )
                    Switch(
                        checked = shouldPrintSummaryLabel,
                        onCheckedChange = { shouldPrintSummaryLabel = it },
                        enabled = !isFinishing && !state.isSaved
                    )
                }
                Button(shape = MaterialTheme.shapes.medium,
                    onClick = {
                        if (isFinishing) return@Button
                        if (state.batchNumber.isBlank()) {
                            scope.launch {
                                snackbarHostState.showSnackbar(
                                    context.getString(R.string.batch_number_required)
                                )
                            }
                            return@Button
                        }
                        isFinishing = true
                        scope.launch {
                            val order = vm.orderForReport()
                            if (order == null) {
                                isFinishing = false
                                return@launch
                            }
                            if (shouldPrintSummaryLabel) {
                                val printResult = PrintHelper.printOrderSummaryLabel(
                                    context = context,
                                    boxNumber = order.boxNumber,
                                    batchNumber = order.batchNumber,
                                    totalWeightKg = state.totalWeight,
                                    boxLengthCm = order.boxLength,
                                    boxWidthCm = order.boxWidth,
                                    boxHeightCm = order.boxHeight
                                )
                                if (printResult.isFailure) {
                                    snackbarHostState.showSnackbar(
                                        context.getString(
                                            R.string.printer_test_fail,
                                            printResult.exceptionOrNull()?.localizedMessage.orEmpty()
                                        )
                                    )
                                    isFinishing = false
                                    return@launch
                                }
                            }
                            vm.saveOrder()
                            snackbarHostState.showSnackbar(context.getString(R.string.order_saved))
                            delay(600)
                            onDone()
                        }
                    },
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                    enabled = state.tareKg != null && state.validDimensions && !state.isLoading && !isFinishing && !state.isSaved,
                    colors = ButtonDefaults.buttonColors(MaterialTheme.colorScheme.secondary)
                ) {
                    Icon(Icons.Default.CheckCircle, null)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.save_and_finish), fontSize = 16.sp)
                }
            }
        }
    ) { padding ->

        if (state.isLoading) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            return@Scaffold
        }

        LazyColumn(
            modifier = Modifier.padding(padding),
            contentPadding = PaddingValues(bottom = 8.dp)
        ) {
            // ─── Общий вес ────────────────────────────────────────────────────
            item {
                Card(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    colors = CardDefaults.cardColors(MaterialTheme.colorScheme.primaryContainer)
                ) {
                    Row(
                        Modifier.padding(horizontal = 20.dp, vertical = 16.dp).fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val formattedWeight = "%.2f".format(state.totalWeight)
                        Column {
                            Text(stringResource(R.string.total_weight),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer)
                            Text(

                            stringResource(R.string.weight_kg, formattedWeight ),
                                fontSize = 40.sp, fontWeight = FontWeight.ExtraBold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(stringResource(R.string.positions_count),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer)
                            Text("${state.positions.size}",
                                fontSize = 40.sp, fontWeight = FontWeight.ExtraBold,
                                color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }

            // ─── Размер коробки ───────────────────────────────────────────────
            item {
                Card(
                    Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                    elevation = CardDefaults.cardElevation(2.dp)
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = state.batchNumber,
                            onValueChange = vm::setBatchNumber,
                            label = { Text(stringResource(R.string.batch_number)) },
                            placeholder = { Text(stringResource(R.string.batch_number_hint)) },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            prefix = { Text(BatchNumber.PREFIX) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            supportingText = {
                                if (state.previousBatchNumber.isNotBlank()) {
                                    Text(stringResource(
                                        R.string.previous_batch_number,
                                        state.previousBatchNumber
                                    ))
                                }
                            }
                        )
                        Text(stringResource(R.string.box_size), fontWeight = FontWeight.Bold)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            val editable = !isFinishing && !state.isSaved
                            BoxDimension(stringResource(R.string.box_l), state.boxL, vm::setBoxL, editable, Modifier.weight(1f))
                            BoxDimension(stringResource(R.string.box_w), state.boxW, vm::setBoxW, editable, Modifier.weight(1f))
                            BoxDimension(stringResource(R.string.box_h), state.boxH, vm::setBoxH, editable, Modifier.weight(1f))
                        }
                        BoxInput(
                            value = state.tareText,
                            onValueChange = { if (it.all { c -> c.isDigit() || c == ',' || c == '.' }) vm.setTare(it) },
                            label = { Text(stringResource(R.string.box_tare)) },
                            enabled = !isFinishing && !state.isSaved,
                            isError = state.tareKg == null,
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                        )

                    }
                }
            }

            // ─── Заголовок списка позиций ─────────────────────────────────────
            item {
                Text(
                    stringResource(R.string.processed_positions),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.outline,
                    modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp)
                )
            }

            item {
                Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                    Column(Modifier.padding(16.dp)) {
                        Text(stringResource(R.string.report_product_totals), fontWeight = FontWeight.Bold)
                        Text(ShareHelper.buildProductTotals(context, state.positions))
                    }
                }
            }

            // ─── Список позиций ───────────────────────────────────────────────
            if (state.positions.isEmpty()) {
                item {
                    Box(
                        Modifier.fillMaxWidth().padding(32.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(stringResource(R.string.no_positions),
                            color = MaterialTheme.colorScheme.outline)
                    }
                }
            } else {
                items(state.positions, key = { it.id }) { pos ->
                    ListItem(
                        headlineContent = {
                            Text(pos.cyclicItemName, fontWeight = FontWeight.SemiBold)
                        },
                        supportingContent = {
                            Text(ShareHelper.buildComposition(context, pos), fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.outline)
                        },
                        trailingContent = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    stringResource(R.string.weight_kg, "%.2f".format(pos.weightKg)),
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontSize = 15.sp
                                )
                                IconButton(
                                    onClick = { deleteTarget = pos },
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Icon(
                                        Icons.Default.Delete, null,
                                        modifier = Modifier.size(18.dp),
                                        tint = MaterialTheme.colorScheme.error
                                    )
                                }
                            }
                        }
                    )
                    HorizontalDivider(modifier = Modifier.padding(start = 16.dp))
                }
            }
        }
    }

    // Диалог удаления позиции
    deleteTarget?.let { pos ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            icon  = { Icon(Icons.Default.Delete, null, tint = MaterialTheme.colorScheme.error) },
            title = { Text(stringResource(R.string.delete_position_from_order_title)) },
            text  = { Text(stringResource(R.string.delete_position_from_order_body, pos.cyclicItemName)) },
            confirmButton = {
                Button(shape = MaterialTheme.shapes.medium,
                    onClick = {
                        scope.launch {
                            vm.deletePosition(pos)
                            deleteTarget = null
                        }
                    },
                    colors = ButtonDefaults.buttonColors(MaterialTheme.colorScheme.error)
                ) { Text(stringResource(R.string.delete)) }
            },
            dismissButton = {
                OutlinedButton(shape = MaterialTheme.shapes.medium, onClick = { deleteTarget = null }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }
}

@Composable
private fun BoxDimension(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    enabled: Boolean,
    modifier: Modifier
) {
    BoxInput(
        value = value,
        onValueChange = { input -> if (input.all { it in '0'..'9' }) onChange(input) },
        modifier = modifier,
        enabled = enabled,
        label = { Text(label) },
        singleLine = true,
        isError = (value.toIntOrNull() ?: 0) <= 0,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
    )
}

@Composable
internal fun BoxInput(
    value: String,
    onValueChange: (String) -> Unit,
    label: @Composable () -> Unit,
    modifier: Modifier,
    singleLine: Boolean,
    keyboardOptions: KeyboardOptions,
    enabled: Boolean = true,
    isError: Boolean = false
) {
    val interactions = remember { MutableInteractionSource() }
    val focused by interactions.collectIsFocusedAsState()
    var field by remember { mutableStateOf(TextFieldValue(value)) }
    LaunchedEffect(focused) {
        if (focused) field = TextFieldValue(value, TextRange(0, value.length))
    }
    OutlinedTextField(
        value = field.copy(text = value),
        onValueChange = { next ->
            field = next
            if (next.text != value) onValueChange(next.text)
        },
        interactionSource = interactions,
        modifier = modifier,
        label = label,
        enabled = enabled,
        isError = isError,
        singleLine = singleLine,
        keyboardOptions = keyboardOptions
    )
}
