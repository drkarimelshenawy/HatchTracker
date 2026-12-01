package com.hatchtracker.app
import org.junit.Test
import org.junit.Assert.*
class BulletinContractTest{
 private fun raw(app:String="hatchtracker")="""{"fields":{"appId":{"stringValue":"$app"},"title":{"stringValue":"Notice"},"body":{"stringValue":"Body"},"active":{"booleanValue":true},"revision":{"integerValue":"1"},"updatedAt":{"timestampValue":"2026-12-01T00:00:00Z"}}}"""
 @Test fun valid(){assertTrue(BulletinContract.parse(raw()).active)}
 @Test(expected=IllegalArgumentException::class) fun otherApp(){BulletinContract.parse(raw("sona3"))}
}
