{
    name: 'witherdoom',
    onModifyPriority() {
        return -6;
    },
    onHit(pokemon, source, move) {
        if (source !== pokemon && move.category === 'Physical') this.effectState.broken = true;
    },
    onBeforeMovePriority: -10,
    onBeforeMove(pokemon) {
        if (!this.effectState.broken) return;
        this.add('cant', pokemon, 'focuspunch', 'Focus Punch');
        return false;
    },
    onOverrideAction(pokemon) {
        const slot = pokemon.getMoveData('darkpulse');
        if (slot) slot.pp = slot.maxpp;
        return 'darkpulse';
    },
    onBasePower(basePower, attacker, defender, move) {
        if (move.id === 'darkpulse') return this.chainModify(1.2);
    },
    onResidual(pokemon) {
        pokemon.removeVolatile('witherdoom');
    }
}
