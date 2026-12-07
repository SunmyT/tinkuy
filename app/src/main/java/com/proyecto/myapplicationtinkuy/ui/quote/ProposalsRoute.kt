package com.proyecto.myapplicationtinkuy.ui.quote

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.proyecto.myapplicationtinkuy.Screen
import com.proyecto.myapplicationtinkuy.data.MarketplaceRepositories
import com.proyecto.myapplicationtinkuy.model.order.ShopOrder
import com.proyecto.myapplicationtinkuy.ui.components.Header
import com.proyecto.myapplicationtinkuy.ui.components.Page

@Composable
internal fun ProposalsRoute(
    ownerId: String?,
    repositories: MarketplaceRepositories,
    orders: List<ShopOrder>,
    go: (Screen) -> Unit,
    openOrder: (ShopOrder) -> Unit,
    dismissed: Set<String>
) {
    if (ownerId == null) {
        Page(Screen.Proposals, go) {
            Column {
                Header("Propuestas recibidas") { go(Screen.History) }
                Text("Inicia sesión para ver tus propuestas.", Modifier.padding(20.dp))
            }
        }
        return
    }

    val factory = remember(ownerId, repositories) {
        viewModelFactory {
            initializer {
                ProposalViewModel(
                    userId = ownerId,
                    proposals = repositories.proposals,
                    quotes = repositories.quotes,
                    acceptAndOrder = repositories::acceptProposal
                )
            }
        }
    }
    val vm: ProposalViewModel = viewModel(key = "proposals-$ownerId", factory = factory)
    val state by vm.state.collectAsStateWithLifecycle()

    // Cuando el pedido nuevo aparece en Room, abrimos su seguimiento.
    LaunchedEffect(state.createdOrderId, orders) {
        val id = state.createdOrderId ?: return@LaunchedEffect
        orders.firstOrNull { it.id.toString() == id }?.let {
            vm.consumeCreatedOrder()
            openOrder(it)
        }
    }

    val requests by vm.requests.collectAsStateWithLifecycle(initialValue = emptyList())
    val sent by vm.sent.collectAsStateWithLifecycle(initialValue = emptyList())
    ProposalsScreen(
        go, state.copy(proposals = state.proposals.filter { !it.proposal.id.startsWith("sample-") && it.proposal.id !in dismissed &&
            it.product?.name !in dismissed }), vm::accept, vm::reject,
        requests.filter { it.producerId == ownerId }, sent, vm::send
    )
}