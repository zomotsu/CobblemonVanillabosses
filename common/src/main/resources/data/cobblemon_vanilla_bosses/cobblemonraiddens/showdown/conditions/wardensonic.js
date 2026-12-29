{
    name: 'wardensonic',
    onOverrideAction(pokemon) {
        const slot = pokemon.getMoveData('boomburst');
        if (slot) slot.pp = slot.maxpp;
        return 'boomburst';
    },
    onModifyMove(move) {
        if (move.id === 'boomburst') move.ignoreImmunity = true;
    },
    onBasePower(basePower, attacker, defender, move) {
        if (move.id === 'boomburst') return this.chainModify(1.5);
    },
    onSourceTryHit(target, source, move) {
        if (move.id !== 'boomburst' || !target || !target.newlySwitched) return;
        this.attrLastMove('[miss]');
        this.add('-miss', source, target);
        return null;
    },
    onResidual(pokemon) {
        pokemon.removeVolatile('wardensonic');
    }
}
