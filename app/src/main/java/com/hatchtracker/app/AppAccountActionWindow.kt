package com.hatchtracker.app

/** A fresh explicit account action is limited to its matching authenticated user and generation. */
internal object AppAccountActionWindow {
    const val DURATION_MS=240_000L
    fun permits(currentUid:String?,expectedUid:String,generation:Long,expectedGeneration:Long,
                actionUid:String?,now:Long,deadline:Long):Boolean =
        expectedUid.isNotBlank()&&currentUid==expectedUid&&actionUid==expectedUid&&
            generation>0&&generation==expectedGeneration&&deadline>=DURATION_MS&&
            now in (deadline-DURATION_MS)..deadline
}
