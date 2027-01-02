package btools.router

import app.northstar.core.route.Curviness
import btools.expressions.BExpressionContextNode
import btools.expressions.BExpressionContextWay
import kotlin.math.abs
import kotlin.math.min

// "Prefer curvy roads": BRouter knows only tags, and none says how curvy a road is. Its path model is the one place that sees
// the shape of the road, and a profile may name its own ("---model:", see BRouterProfiles.CURVY_MODEL). BRouter's classes for
// that are only visible in this package. Costs as BRouter's StdPath, without what Northstar's profiles don't use (climbs, bicycles).

/** Made by BRouter from its name (kept in app/proguard-rules.pro). */
@Suppress("unused")
private class CurvyModel : OsmPathModel() {
    lateinit var way: BExpressionContextWay
    private var straightCost = -1
    private var curvesCount = -1

    override fun createPrePath(): OsmPrePath? = null
    override fun createPath(): OsmPath = CurvyPath()

    override fun init(expctxWay: BExpressionContextWay, expctxNode: BExpressionContextNode, keyValues: Map<String, String>?) {
        way = expctxWay
        straightCost = way.getOutputVariableIndex("straightcost", true)
        curvesCount = way.getOutputVariableIndex("curvescount", true)
    }

    /** What a straight road costs on top, as a share of its costs. */
    fun straightCost(): Double = way.getBuildInVariable(straightCost).toDouble()
    /** False in town and the like: its corners are no fun. */
    fun curvesCount(): Boolean = way.getBuildInVariable(curvesCount) > 0
}

private class CurvyPath : OsmPath() {
    private var bends = 0.0
    private var beforeM = 0.0
    private var seconds = 0.0

    override fun init(orig: OsmPath) {
        orig as CurvyPath
        bends = orig.bends; beforeM = orig.beforeM; seconds = orig.seconds
    }

    override fun resetState() { bends = 0.0; beforeM = 0.0; seconds = 0.0 }

    override fun processWaySection(
        rc: RoutingContext, dist: Double, deltaH: Double, elevation: Double, angle: Double, cosangle: Double,
        isStartpoint: Boolean, nsection: Int, lastpriorityclassifier: Int,
    ): Double {
        val model = rc.pm as CurvyModel
        val way = rc.expctxWay
        val junction = nsection == 0
        // Turning off is not a bend, going on along the same road is
        val turnsOff = junction && abs(angle) > if (priorityclassifier == lastpriorityclassifier) SAME_KIND_DEG else OTHER_KIND_DEG
        val bend = model.curvesCount() && !isStartpoint && !turnsOff
        bends = Curviness.after(bends, if (bend) angle else 0.0, beforeM, dist)
        beforeM = dist
        val straight = if (model.curvesCount()) Curviness.straightness(bends) else 1.0
        // StdPath charges every bend as a turn: here only junctions
        val turn = if (junction) ((1 - cosangle) * way.turncost + 0.2).toInt() else 0
        val cost = way.costfactor * (1 + model.straightCost() * straight)
        message?.let { it.linkturncost += turn; it.turnangle = angle.toFloat(); it.costfactor = cost.toFloat() }
        return turn + dist * cost + 0.5
    }

    override fun processTargetNode(rc: RoutingContext): Double {
        val tags = targetNode.nodeDescription ?: return 0.0
        val access = rc.expctxWay.nodeAccessGranted != 0f
        rc.expctxNode.evaluate(access, tags)
        val cost = rc.expctxNode.initialcost
        if (cost >= CLOSED) return -1.0
        message?.let { it.linknodecost += cost.toInt(); it.nodeKeyValues = rc.expctxNode.getKeyValueDescription(access, tags) }
        return cost.toDouble()
    }

    override fun computeKinematic(rc: RoutingContext, dist: Double, deltaH: Double, detailMode: Boolean) {
        if (!detailMode) return
        val limit = rc.expctxWay.maxspeed / 3.6
        seconds += dist / if (limit > 0) min(rc.maxSpeed, limit) else rc.maxSpeed
    }

    override fun elevationCorrection() = 0
    override fun definitlyWorseThan(p: OsmPath): Boolean = cost > p.cost
    override fun getTotalTime(): Double = seconds

    private companion object {
        const val SAME_KIND_DEG = 50.0
        const val OTHER_KIND_DEG = 25.0
        /** BRouter's price for a node nobody may pass. */
        const val CLOSED = 1_000_000f
    }
}
