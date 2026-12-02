package com.hatchtracker.app
import org.junit.Test
import org.junit.Assert.*
class CatalogOrderTest{
 @Test fun editKeepsOrder(){val w=Workspace.seeded();val item=w.items.first();assertEquals(w.items.map{it.id},w.save(item.copy(name="Renamed")).items.map{it.id})}
 @Test fun moveDoesNotLoseProducts(){val w=Workspace.seeded();val moved=w.moveProduct("product-1",1);assertEquals("product-1",moved.items[1].id);assertEquals(w.items.toSet(),moved.items.toSet());assertEquals(moved,WorkspaceCodec.decode(WorkspaceCodec.encode(moved).toString(Charsets.UTF_8)))}
}
