# R8 sometimes narrows emitAbort's Continuation parameter to ContinuationImpl and sometimes not, depending on the
# machine, so release builds wouldn't match byte for byte. Kept from optimizing, it comes out the same everywhere.
-keepclassmembers,allowobfuscation,allowshrinking class kotlinx.coroutines.flow.FlowKt__LimitKt {
    *** emitAbort$FlowKt__LimitKt(...);
}
