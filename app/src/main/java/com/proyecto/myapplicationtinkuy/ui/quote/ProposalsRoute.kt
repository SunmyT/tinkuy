package com.proyecto.myapplicationtinkuy.ui.quote

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.proyecto.myapplicationtinkuy.Screen
import com.proyecto.myapplicationtinkuy.data.MarketplaceRepositories
import com.proyecto.myapplicationtinkuy.model.order.ShopOrder
import com.proyecto.myapplicationtinkuy.sync.SyncStatus
import com.proyecto.myapplicationtinkuy.ui.components.Header
import com.proyecto.myapplicationtinkuy.ui.components.Page

@Composable
// Conecta la pantalla de propuestas con sus datos y operaciones.
internal fun ProposalsRoute(
    ownerId: String?,
    repositories: MarketplaceRepositories,
    orders: List<ShopOrder>,
    go: (Screen) -> Unit,
    openOrder: (ShopOrder) -> Unit,
    dismissed: Set<String>,
    producerMode: Boolean,
    back: () -> Unit,
    products: List<com.proyecto.myapplicationtinkuy.model.catalog.CatalogProduct>,
    openRecord: (Screen, String) -> Unit
) {
    if (ownerId == null) {
        Page(Screen.Proposals, go) {
            Column {
                Header("Propuestas recibidas", back = back)
                Text("Inicia sesión para ver tus propuestas.", Modifier.padding(20.dp))
            }
        }
        return
    }

    val vm = proposalViewModel(ownerId, producerMode, repositories)
    val state by vm.state.collectAsStateWithLifecycle()
    OpenCreatedProposalOrder(state.createdOrderId, orders, vm, openOrder)

    var attempts by remember { mutableIntStateOf(0) }
    val producerData = if (producerMode) {
        val source = remember(vm, attempts) {
            combine(vm.requests, vm.sent) { requests, sent ->
                Result.success(requests.filter { it.producerId == ownerId } to sent)
            }.catch { emit(Result.failure(it)) }
        }
        source.collectAsStateWithLifecycle(initialValue = null).value
    } else null
    val data = producerData?.getOrNull()
    ProposalsScreen(
        go, state.copy(proposals = state.proposals.filter { !it.proposal.id.startsWith("sample-") && it.proposal.id !in dismissed &&
            it.productId !in dismissed }.takeUnless { producerMode }.orEmpty()), vm::accept, vm::reject,
        data?.first.orEmpty(), data?.second.orEmpty(), vm::send,
        producerMode, producerData == null, producerData?.isFailure == true, { attempts++ }, back,
        products.associateBy { it.id }, openRecord
    )
}

@Composable
// Prepara el ViewModel que gestiona las propuestas de la cuenta.
internal fun proposalViewModel(
    ownerId: String,
    producerMode: Boolean,
    repositories: MarketplaceRepositories
): ProposalViewModel {
    val factory = remember(ownerId, repositories) {
        viewModelFactory {
            initializer {
                ProposalViewModel(ownerId, repositories.proposals, repositories.quotes, repositories::acceptProposal)
            }
        }
    }
    return viewModel(key = "proposals-$ownerId-$producerMode", factory = factory)
}

@Composable
// Abre el pedido generado al aceptar una propuesta.
internal fun OpenCreatedProposalOrder(
    orderId: String?,
    orders: List<ShopOrder>,
    vm: ProposalViewModel,
    openOrder: (ShopOrder) -> Unit
) {
    val state by vm.state.collectAsStateWithLifecycle()
    LaunchedEffect(orderId, orders, state.error) {
        if (orderId == null) return@LaunchedEffect
        val order = orders.firstOrNull { it.id == orderId }
        if (order?.syncStatus == SyncStatus.SYNCED) {
            vm.consumeCreatedOrder()
            openOrder(order)
        }
    }
}
