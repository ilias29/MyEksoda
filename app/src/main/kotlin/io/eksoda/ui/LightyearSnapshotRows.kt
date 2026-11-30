package io.eksoda.ui

import io.eksoda.core.database.entity.DividendRow
import io.eksoda.core.database.entity.HoldingSnapshotRow
import io.eksoda.core.database.entity.PortfolioSnapshotRow
import io.eksoda.engine.finance.LightyearSnapshotImport

internal fun LightyearSnapshotImport.Valuations.valuationRows() = rows.map {
    PortfolioSnapshotRow(
        "Lightyear",
        it.date.toString(),
        it.valueMinor,
        it.depositedMinor,
        it.withdrawnMinor,
    )
}

internal fun LightyearSnapshotImport.Valuations.holdingRows() = holdings.map {
    HoldingSnapshotRow(
        "Lightyear",
        it.instrument,
        it.day.toString(),
        it.quantity.stripTrailingZeros().toPlainString(),
        it.valueMinor,
        it.costMinor,
    )
}

internal fun LightyearSnapshotImport.Dividends.dividendRows() = rows.map {
    DividendRow(
        "Lightyear",
        it.reference,
        it.day.toString(),
        it.instrument,
        it.currency,
        it.gross.stripTrailingZeros().toPlainString(),
        it.withheld.stripTrailingZeros().toPlainString(),
        it.fee.stripTrailingZeros().toPlainString(),
        it.eurRate.stripTrailingZeros().toPlainString(),
        it.netMinor,
    )
}

internal fun LightyearSnapshotImport.Portfolio.portfolioRows() = rows.map {
    PortfolioSnapshotRow(
        "Lightyear",
        it.date.toString(),
        it.valueMinor,
        it.depositedMinor,
        it.withdrawnMinor,
    )
}

internal fun LightyearSnapshotImport.Holdings.holdingRows() = rows.map {
    HoldingSnapshotRow(
        "Lightyear",
        it.instrument,
        it.day.toString(),
        it.quantity.stripTrailingZeros().toPlainString(),
        it.valueMinor,
        it.costMinor,
    )
}
