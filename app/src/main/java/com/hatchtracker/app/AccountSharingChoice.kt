package com.hatchtracker.app

/** Deny legacy, absent, declined or other-account decisions without translating them to consent. */
internal object AccountSharingChoice {
    const val INLINE_NOTICE=2
    const val DECISION_WINDOW_MS=240_000L
    fun isFresh(now:Long,deadline:Long):Boolean =
        deadline >= DECISION_WINDOW_MS && now in (deadline-DECISION_WINDOW_MS)..deadline
    fun permits(currentUid:String,decisionUid:String?,notice:Int,affirmed:Boolean):Boolean =
        currentUid.isNotBlank()&&decisionUid==currentUid&&notice==INLINE_NOTICE&&affirmed
}
