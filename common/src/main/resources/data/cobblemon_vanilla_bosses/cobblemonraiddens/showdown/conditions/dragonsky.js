{
    name: 'dragonsky',
    onBeforeMovePriority: -10,
    onBeforeMove(pokemon) {
        this.add('-prepare', pokemon, 'Fly');
        return false;
    },
    onInvulnerability(target, source, move) {
        if (source !== target) return false;
    },
    onResidual(pokemon) {
        pokemon.removeVolatile('dragonsky');
    }
}
