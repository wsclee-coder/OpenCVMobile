// Shim for __kmpc_dispatch_deinit, added to the OpenMP runtime in LLVM 19
// (NDK r28+). nihui's opencv-mobile static libs reference it, but NDK r27's
// libomp.a only provides the older per-size __kmpc_dispatch_fini_* entry
// points. In upstream libomp, dispatch cleanup is deferred to thread exit and
// both fini_* and deinit are effectively no-ops, so a no-op body is correct.

extern "C" void __kmpc_dispatch_deinit(void* /*loc*/, int /*gtid*/) {}
