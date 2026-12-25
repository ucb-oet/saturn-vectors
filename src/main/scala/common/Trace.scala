package saturn.common

import chisel3._
import org.chipsalliance.cde.config._
import eventtrace.{Collection, EventTrace}
import saturn.mem.MemRequest

/** What EventTrace records of Saturn, in configs that trace: each micro-op, the manual's unit of dispatch, from its
  * dispatch until the backend frees its age tag or, for a store, until memory has acknowledged it; and each request that
  * loads and stores send to memory. An instruction becomes one micro-op, one per page when its access crosses pages, or
  * one per element in the iterative fault checker. The scatter-gather unit's requests are not traced.
  */
object SaturnTrace {

  /** Where a micro-op is, by the manual's stages. */
  object VuopStage extends ChiselEnum {
    val Dispatch = Value // the dispatch queue
    val Issue    = Value // its issue queues
    val Sequence = Value // the load, store, or execute sequencer that frees its age tag
    val Memory   = Value // of a store: its age tag is free, and memory has not acknowledged all of its requests
  }

  /** Why the micro-op at the head of the dispatch queue waits: a sequencer it needs holds an older micro-op, and that
    * sequencer's issue queue, if it has entries, is full.
    */
  object VuopStallCause extends ChiselEnum {
    val load    = Value // the load sequencer
    val store   = Value // the store sequencer
    val special = Value // the special sequencer
    val execute = Value // an execute sequencer
  }

  /** One micro-op. */
  class Vuop(host: EventTrace.ObjectType)(implicit p: Parameters) extends EventTrace.ObjectType("vuop") {
    private val inst = new VectorIssueInst
    val instruction = parent(host)                    // the host core's instruction it comes from
    val pc          = const(inst.pc.cloneType)
    val bits        = const(inst.bits.cloneType)
    val vat         = const(inst.vat.cloneType)       // its age tag, unique among live micro-ops not in Memory
    val debug_id    = const(inst.debug_id.cloneType)  // counts dispatches, so it is unique among live micro-ops
    val vstart      = const(inst.vstart.cloneType)    // with vl, bounds the elements it covers
    val vl          = const(inst.vconfig.vl.cloneType)
    val stage       = mutable(VuopStage())
  }

  /** Where a load request is. */
  object LoadStage extends ChiselEnum {
    val Memory  = Value // sent, and not answered yet
    val Reorder = Value // its data waits for older requests' data
    val Resend  = Value // its data was dropped, as the reorder buffer was full; it must be sent again
  }

  /** One request of a load micro-op, of up to mLen bits, from when it is sent until its data leaves in order. */
  class LoadRequest(from: Vuop)(implicit p: Parameters) extends EventTrace.ObjectType("vload") {
    private val req = new MemRequest(bytes = 1, tagBits = 1) // for the width of its address, which neither changes
    val vuop  = parent(from)
    val addr  = const(req.addr.cloneType)
    val stage = mutable(LoadStage())
  }

  /** Where a store request is. */
  object StoreStage extends ChiselEnum {
    val Memory  = Value // sent, and not acknowledged yet
    val Reorder = Value // its acknowledgement waits for older requests'
  }

  /** One request of a store micro-op, of up to mLen bits, from when it is sent until it is acknowledged in order. */
  class StoreRequest(from: Vuop)(implicit p: Parameters) extends EventTrace.ObjectType("vstore") {
    private val req = new MemRequest(bytes = 1, tagBits = 1) // for the width of its address, which neither changes
    val vuop  = parent(from)
    val addr  = const(req.addr.cloneType)
    val stage = mutable(StoreStage())
  }
}

/** EventTrace: the micro-ops, which Saturn's glue for a host core declares and binds for the modules it builds; `None`
  * where the glue binds none, as Shuttle's.
  */
case object SaturnTraceVuops extends Field[Option[Collection[SaturnTrace.Vuop]]](None)
