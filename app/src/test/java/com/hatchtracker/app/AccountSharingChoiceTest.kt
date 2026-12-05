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
}
