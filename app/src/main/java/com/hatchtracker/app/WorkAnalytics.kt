package com.hatchtracker.app

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit

data class AnalyticsRange(val from:LocalDate,val to:LocalDate){
    init{require(!to.isBefore(from))}
    val days:Long get()=ChronoUnit.DAYS.between(from,to)+1
    fun preceding():AnalyticsRange=AnalyticsRange(from.minusDays(days),from.minusDays(1))
    override fun toString()="$from — $to"
}
data class AnalyticsFilters(val customer:String?=null,val product:String?=null,val method:String?=null,val hatch:String?=null){
    fun matches(r:Hatch)= (customer==null||r.customerId==customer)&&(method==null||r.methodId==method)&&
        (hatch==null||r.hatchId==hatch)&&(product==null||(r.consumption[product]?.signum()?:0)>0)
}
data class ActivityStats(val id:String,val name:String,val birds:Long,val records:Int,val days:Int)
data class ProductStats(val id:String,val name:String,val unit:String,val current:BigDecimal,val previous:BigDecimal)
data class MonthlyStats(val range:AnalyticsRange,val birds:Long,val records:Int,val days:Int)
data class PeriodStats(val birds:Long,val records:Int,val hatches:Int,val customers:Int,val days:Int,val unnamedRecords:Int)
data class AnalyticsSnapshot(val currentRange:AnalyticsRange,val previousRange:AnalyticsRange,val current:PeriodStats,val previous:PeriodStats,
    val hatches:List<ActivityStats>,val customers:List<ActivityStats>,val products:List<ProductStats>,val months:List<MonthlyStats>,
    val filters:List<Pair<String,String>>)

object WorkAnalytics {
    fun calculate(w:Workspace,range:AnalyticsRange,filters:AnalyticsFilters=AnalyticsFilters()):AnalyticsSnapshot{
        val records=w.records.filter(filters::matches)
        val names=w.items.associateBy{it.id}
        fun within(r:AnalyticsRange)=records.filter{!it.day.isBefore(r.from)&&!it.day.isAfter(r.to)}
        fun stats(rows:List<Hatch>):PeriodStats{
            val t=w.summarize(rows)
            return PeriodStats(t.birds,t.hatches,rows.map{it.hatchId}.filter{it.isNotBlank()}.distinct().size,t.customers,t.days,rows.count{it.hatchId.isBlank()})
        }
        val previous=range.preceding()
        val currentRows=within(range);val previousRows=within(previous)
        val c=w.summarize(currentRows);val p=w.summarize(previousRows)
        fun activity(groups:Map<String,List<Hatch>>):List<ActivityStats> = groups.map{(id,rows)->
            val t=w.summarize(rows)
            ActivityStats(id,if(id.isBlank())"" else names[id]?.name?:id,t.birds,t.hatches,t.days)
        }.sortedWith(compareByDescending<ActivityStats>{it.birds}.thenByDescending{it.records}.thenBy{it.name}.thenBy{it.id})
        val products=w.items.filter{it.kind==CatalogKind.PRODUCT&&(filters.product==null||it.id==filters.product)}
            .map{ProductStats(it.id,it.name,it.unit,c.consumption[it.id]?:BigDecimal.ZERO,p.consumption[it.id]?:BigDecimal.ZERO)}
        val endMonth=YearMonth.from(range.to)
        val months=(5 downTo 0).map{offset->
            val month=endMonth.minusMonths(offset.toLong())
            val period=AnalyticsRange(month.atDay(1),minOf(month.atEndOfMonth(),range.to))
            val t=w.summarize(within(period))
            MonthlyStats(period,t.birds,t.hatches,t.days)
        }
        val labels=listOf("Customer" to filters.customer,"Product" to filters.product,"Method" to filters.method,"Hatch" to filters.hatch)
            .mapNotNull{(label,id)->id?.let{label to (names[it]?.name?:it)}}
        return AnalyticsSnapshot(range,previous,stats(currentRows),stats(previousRows),activity(currentRows.groupBy{it.hatchId}),activity(currentRows.groupBy{it.customerId}),products,months,labels)
    }
    fun rank(rows:List<ActivityStats>,byRecords:Boolean)=if(!byRecords)rows else rows.sortedWith(compareByDescending<ActivityStats>{it.records}.thenByDescending{it.birds}.thenBy{it.name}.thenBy{it.id})
    /** Undefined at zero baseline: show no percentage rather than inventing a growth rate. */
    fun percent(current:Long,previous:Long):BigDecimal?=if(previous==0L)null else
        BigDecimal.valueOf(current).subtract(BigDecimal.valueOf(previous)).multiply(BigDecimal(100)).divide(BigDecimal.valueOf(previous),1,RoundingMode.HALF_UP)
}
