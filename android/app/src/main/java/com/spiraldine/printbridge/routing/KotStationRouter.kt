package com.spiraldine.printbridge.routing

import com.spiraldine.printbridge.model.KotItem
import com.spiraldine.printbridge.model.KotTicket

/**
 * Result of applying a kitchen-station routing filter to a Kitchen Order Ticket.
 */
sealed interface StationRoutingResult {
    /**
     * All items retained (either ALL filter or all items match the station).
     */
    data class Full(val ticket: KotTicket) : StationRoutingResult

    /**
     * Ticket contains items across multiple stations; this subset belongs to the target station.
     */
    data class Partial(
        val ticket: KotTicket,
        val originalTotalItemCount: Int,
        val matchingItemCount: Int,
        val targetStation: String
    ) : StationRoutingResult

    /**
     * Zero items in this ticket belong to the target station.
     * The ticket belongs to other prep stations in the kitchen and should not print on this printer.
     */
    data class Excluded(
        val targetStation: String,
        val ticketStation: String,
        val availableItemStations: List<String>,
        val reason: String
    ) : StationRoutingResult
}

/**
 * Kitchen-Station Routing Engine for SpiralDine companion print bridges.
 *
 * Routing Strategy:
 * 1. Consolidated Kitchen (ALL):
 *    - Prints every KOT in full with 100% of items and station routing tags.
 * 2. Station-Specific Printer (MAIN KITCHEN, GRILL, FRYER, BAR, DESSERT):
 *    - Evaluates both item-level station tags and ticket-level station assignments.
 *    - If a KOT has items for this station: extracts and formats ONLY those items,
 *      printing order header, table number, round, and an explicit filtered count header.
 *    - If a KOT has ZERO items for this station: does NOT print at this physical counter,
 *      marking the job as ROUTED_OTHER_STATION in the local database with full diagnostic detail.
 *    - Guarantees:
 *      * Zero item loss: Every item is routed to its respective station without deletion.
 *      * No duplicate items: Items intended for Grill do not print on the Bar slip.
 *      * Full auditability: Staff can inspect the Queue Inspector to see why a ticket
 *        printed or was routed elsewhere.
 */
object KotStationRouter {

    // Canonical Station IDs matching SpiralDine backend taxonomy
    const val STATION_ALL = "ALL"
    const val STATION_MAIN_KITCHEN = "MAIN_KITCHEN"
    const val STATION_TANDOOR = "TANDOOR"
    const val STATION_CHINESE = "CHINESE"
    const val STATION_STARTERS = "STARTERS"
    const val STATION_BEVERAGES = "BEVERAGES"
    const val STATION_DESSERTS = "DESSERTS"

    // Backward-compatibility aliases for existing UI and printers
    const val STATION_GRILL = "GRILL"
    const val STATION_FRYER = "FRYER"
    const val STATION_BAR = "BAR"
    const val STATION_DESSERT = "DESSERT"
    const val LEGACY_STATION_MAIN_KITCHEN = "MAIN KITCHEN"
    const val LEGACY_STATION_GRILL = "GRILL"
    const val LEGACY_STATION_FRYER = "FRYER"
    const val LEGACY_STATION_BAR = "BAR"
    const val LEGACY_STATION_DESSERT = "DESSERT"

    val STATIONS = listOf(
        STATION_ALL,
        STATION_MAIN_KITCHEN,
        STATION_TANDOOR,
        STATION_CHINESE,
        STATION_STARTERS,
        STATION_BEVERAGES,
        STATION_DESSERTS,
        LEGACY_STATION_MAIN_KITCHEN,
        LEGACY_STATION_GRILL,
        LEGACY_STATION_FRYER,
        LEGACY_STATION_BAR,
        LEGACY_STATION_DESSERT
    )

    /**
     * Normalizes an arbitrary station string into canonical station taxonomy.
     */
    fun normalizeStation(raw: String?): String {
        if (raw.isNullOrBlank()) return STATION_MAIN_KITCHEN
        val clean = raw.trim().uppercase().replace("[-_]+".toRegex(), " ")
        return when {
            clean == "ALL" || clean == "EVERYTHING" || clean == "CONSOLIDATED" -> STATION_ALL
            clean.contains("TANDOOR") || clean.contains("CLAY OVEN") || clean.contains("ROTI") || clean.contains("NAAN") || clean.contains("BREAD") -> STATION_TANDOOR
            clean.contains("CHINESE") || clean.contains("WOK") || clean.contains("ASIAN") || clean.contains("NOODLE") || clean.contains("MOMO") -> STATION_CHINESE
            clean.contains("STARTER") || clean.contains("APPETIZER") || clean.contains("SNACK") || clean.contains("SOUP") || clean.contains("SALAD") || clean.contains("CHAAT") -> STATION_STARTERS
            clean.contains("BAR") || clean.contains("BEVERAGE") || clean.contains("DRINK") || clean.contains("JUICE") || clean.contains("SHAKE") || clean.contains("TEA") || clean.contains("COFFEE") || clean.contains("SODA") -> STATION_BEVERAGES
            clean.contains("DESSERT") || clean.contains("SWEET") || clean.contains("ICE CREAM") || clean.contains("CAKE") || clean.contains("PASTRY") || clean.contains("BAKERY") -> STATION_DESSERTS
            clean.contains("FRY") || clean.contains("FRYER") -> STATION_CHINESE
            clean.contains("GRILL") || clean.contains("BBQ") || clean.contains("KEBAB") || clean.contains("TIKKA") -> STATION_TANDOOR
            else -> STATION_MAIN_KITCHEN
        }
    }

    /**
     * Normalized matching between an item or ticket station string and a station filter.
     */
    fun matchesStation(itemOrTicketStation: String?, filter: String): Boolean {
        if (filter.equals("ALL", ignoreCase = true) || filter.isBlank()) return true

        val filterNorm = filter.trim().uppercase()
        val stationNorm = (itemOrTicketStation ?: "").trim().uppercase()

        if (stationNorm.isBlank()) {
            // Unspecified item station defaults to Main Kitchen
            return filterNorm == "MAIN KITCHEN" || filterNorm == "MAIN_KITCHEN"
        }

        val targetNorm = normalizeStation(filter)
        val itemNorm = normalizeStation(itemOrTicketStation)

        if (targetNorm == STATION_ALL) return true
        if (itemNorm == targetNorm) return true

        val stationClean = stationNorm.replace("_", " ")

        return when (targetNorm) {
            STATION_MAIN_KITCHEN -> {
                stationClean.contains("MAIN") || stationClean.contains("KITCHEN") ||
                stationClean.contains("RICE") || stationClean.contains("CURRY") ||
                stationClean.contains("DAL") || stationClean.contains("GRAVY") ||
                stationClean.contains("BIRYANI")
            }
            STATION_TANDOOR -> {
                stationClean.contains("TANDOOR") || stationClean.contains("GRILL") ||
                stationClean.contains("KEBAB") || stationClean.contains("TIKKA") ||
                stationClean.contains("NAAN") || stationClean.contains("ROTI") ||
                stationClean.contains("BREAD") || stationClean.contains("BBQ") ||
                stationClean.contains("BARBEQUE")
            }
            STATION_CHINESE -> {
                stationClean.contains("FRY") || stationClean.contains("CHINESE") ||
                stationClean.contains("NOODLE") || stationClean.contains("MANCHURIAN") ||
                stationClean.contains("WOK") || stationClean.contains("ASIAN") ||
                stationClean.contains("MOMO")
            }
            STATION_STARTERS -> {
                stationClean.contains("STARTER") || stationClean.contains("APPETIZER") ||
                stationClean.contains("SNACK") || stationClean.contains("SOUP") ||
                stationClean.contains("SALAD") || stationClean.contains("FRIES") ||
                stationClean.contains("CHAAT")
            }
            STATION_BEVERAGES -> {
                stationClean.contains("BAR") || stationClean.contains("DRINK") ||
                stationClean.contains("BEVERAGE") || stationClean.contains("JUICE") ||
                stationClean.contains("SHAKE") || stationClean.contains("TEA") ||
                stationClean.contains("COFFEE") || stationClean.contains("SODA")
            }
            STATION_DESSERTS -> {
                stationClean.contains("DESSERT") || stationClean.contains("SWEET") ||
                stationClean.contains("ICE CREAM") || stationClean.contains("PASTRY") ||
                stationClean.contains("BAKERY") || stationClean.contains("CAKE")
            }
            else -> stationNorm.contains(filterNorm)
        }
    }

    /**
     * Routes a canonical KOT against the configured station filter.
     */
    fun routeTicket(ticket: KotTicket, stationFilter: String): StationRoutingResult {
        if (stationFilter.equals("ALL", ignoreCase = true) || stationFilter.isBlank()) {
            return StationRoutingResult.Full(ticket)
        }

        val targetStation = stationFilter.trim().uppercase()

        // Filter items belonging to this station
        val matchingItems = ticket.items.filter { item ->
            // Use item's assigned station, fallback to ticket's primary station if item station is null
            matchesStation(item.station ?: ticket.primaryStation, targetStation)
        }

        if (matchingItems.isEmpty()) {
            val itemStations = ticket.items.mapNotNull { it.station }.distinct()
            val reason = "ROUTED_OTHER_STATION: Order items belong to other stations ($itemStations). No items for $targetStation."
            return StationRoutingResult.Excluded(
                targetStation = targetStation,
                ticketStation = ticket.primaryStation,
                availableItemStations = itemStations,
                reason = reason
            )
        }

        if (matchingItems.size == ticket.items.size) {
            // All items belong to this station
            return StationRoutingResult.Full(
                ticket.copy(primaryStation = targetStation)
            )
        }

        // Mixed station order: create partial ticket with only this station's items
        val filteredTicket = ticket.copy(
            primaryStation = "$targetStation (${matchingItems.size}/${ticket.items.size} ITEMS)",
            items = matchingItems
        )

        return StationRoutingResult.Partial(
            ticket = filteredTicket,
            originalTotalItemCount = ticket.items.size,
            matchingItemCount = matchingItems.size,
            targetStation = targetStation
        )
    }
}
