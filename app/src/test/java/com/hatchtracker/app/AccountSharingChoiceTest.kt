package com.hatchtracker.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AccountSharingChoiceTest {
    @Test fun affirmingCurrentNoticeAllowsOnlyThisAccount(){
        assertTrue(AccountSharingChoice.permits("a","a",AccountSharingChoice.INLINE_NOTICE,true))
        assertFalse(AccountSharingChoice.permits("b","a",AccountSharingChoice.INLINE_NOTICE,true))
        assertFalse(AccountSharingChoice.permits("","",AccountSharingChoice.INLINE_NOTICE,true))
    }
    @Test fun absentDeclinedOrOldNoticeNeverAllowsReporting(){
        assertFalse(AccountSharingChoice.permits("a",null,0,false))
        assertFalse(AccountSharingChoice.permits("a","a",0,true))
        assertFalse(AccountSharingChoice.permits("a","a",1,true))
        assertFalse(AccountSharingChoice.permits("a","a",AccountSharingChoice.INLINE_NOTICE,false))
    }
    @Test fun expiredOrClockRolledBackDecisionCannotReport(){
        val before=1_000_000L
        val deadline=before+AccountSharingChoice.DECISION_WINDOW_MS
        assertTrue(AccountSharingChoice.isFresh(before,deadline))
        assertTrue(AccountSharingChoice.isFresh(deadline,deadline))
        assertFalse(AccountSharingChoice.isFresh(before-1,deadline))
        assertFalse(AccountSharingChoice.isFresh(deadline+1,deadline))
        assertFalse(AccountSharingChoice.isFresh(before,-1L))
    }
}
