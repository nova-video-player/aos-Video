// Copyright 2026 Nova Video Player
//
// Licensed under the Apache License, Version 2.0 (the "License");
// you may not use this file except in compliance with the License.
// You may obtain a copy of the License at
//
//      http://www.apache.org/licenses/LICENSE-2.0
//
// Unless required by applicable law or agreed to in writing, software
// distributed under the License is distributed on an "AS IS" BASIS,
// WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
// See the License for the specific language governing permissions and
// limitations under the License.
package com.archos.mediacenter.video.ui.data.mapper

import android.database.Cursor
import com.archos.mediacenter.video.ui.model.LibraryBucket
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal suspend fun Cursor.readBuckets(isRatingTab: Boolean): List<LibraryBucket> {
    val result = ArrayList<LibraryBucket>()
    use { c ->
        if (!c.moveToFirst()) return emptyList()
        val idCol = c.getColumnIndex("_id")
        val nameCol = c.getColumnIndex("name")
        val listCol = c.getColumnIndex("list")
        val countCol = c.getColumnIndex("number")
        do {
            currentCoroutineContext().ensureActive()
            val id = if (idCol >= 0) c.getLong(idCol) else result.size.toLong()
            val rawName = if (nameCol >= 0) c.getString(nameCol).orEmpty() else ""
            val listCsv = if (listCol >= 0) c.getString(listCol).orEmpty() else ""
            val count = if (countCol >= 0) c.getInt(countCol) else 0
            if (rawName.isNotBlank() && listCsv.isNotBlank()) {
                val label = if (isRatingTab) "★ $rawName+" else rawName
                result.add(
                    LibraryBucket(
                        id = id,
                        label = label,
                        idsCsv = listCsv,
                        count = count
                    )
                )
            }
        } while (c.moveToNext())
    }
    return result
}
