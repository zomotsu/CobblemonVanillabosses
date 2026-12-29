{
    name: 'dragondive',
    onBeforeMovePriority: -10,
    onBeforeMove(pokemon, target, move) {
        if (move.id === 'dragonrush') return;
        this.actions.useMove('dragonrush', pokemon);
        return false;
    },
    onModifyMove(move) {
        if (move.id !== 'dragonrush') return;
        move.ignoreImmunity = true;
        move.accuracy = true;
        delete move.secondaries;
    },
    onBasePower(basePower, attacker, defender, move) {
        if (move.id === 'dragonrush') return this.chainModify(1.5);
    },
    onResidual(pokemon) {
        pokemon.removeVolatile('dragondive');
    }
}
