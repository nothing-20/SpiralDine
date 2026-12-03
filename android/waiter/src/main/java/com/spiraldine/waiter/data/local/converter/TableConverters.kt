package com.spiraldine.waiter.data.local.converter

import androidx.room.TypeConverter
import com.spiraldine.waiter.data.model.TableStatus
import com.spiraldine.waiter.data.model.TableSubStatus

/**
 * Room type converters for TableStatus and TableSubStatus.
 * Fail-closed: missing or corrupted strings map to TableStatus.UNKNOWN.
 */
class TableConverters {

    @TypeConverter
    fun fromTableStatus(status: TableStatus?): String {
        return status?.name ?: TableStatus.UNKNOWN.name
    }

    @TypeConverter
    fun toTableStatus(value: String?): TableStatus {
        return TableStatus.fromRaw(value)
    }

    @TypeConverter
    fun fromTableSubStatus(subStatus: TableSubStatus?): String {
        return subStatus?.name ?: TableSubStatus.NONE.name
    }

    @TypeConverter
    fun toTableSubStatus(value: String?): TableSubStatus {
        return TableSubStatus.fromRaw(value)
    }
}
