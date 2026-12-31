package com.nablzz.addons.flint.path.sim;

/** The contract checks on the mod's own planner and steering. */
class NavContractTest extends ContractChecks {
    @Override
    SimNav nav() {
        return SimNav.real();
    }
}
