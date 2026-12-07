package com.hatchtracker.app

import org.junit.Assert.*
import org.junit.Test

class AppAccountActionWindowTest {
    private val start=1_000_000L
    private val deadline=start+AppAccountActionWindow.DURATION_MS
    private fun permits(current:String?="acct", action:String?="acct", generation:Long=2, saved:Long=2, now:Long=start, until:Long=deadline)=
        AppAccountActionWindow.permits(current,"acct",generation,saved,action,now,until)

    @Test fun allowsOnlyFreshMatchingAction(){
        assertTrue(permits())
        assertTrue(permits(now=deadline))
        assertFalse(permits(now=start-1))
        assertFalse(permits(now=deadline+1))
    }

    @Test fun rejectsSignOutAccountChangeOldWorkAndAbsentAction(){
        assertFalse(permits(current=null))
        assertFalse(permits(current="other"))
        assertFalse(permits(action=null))
        assertFalse(permits(action="other"))
        assertFalse(permits(generation=1))
        assertFalse(permits(saved=3))
        assertFalse(permits(generation=0,saved=0))
        assertFalse(permits(until=-1L))
    }
}
