{
    name: 'guardianspikes',
    onDamagingHit(damage, target, source, move) {
        if (!source || source === target || this.effectState.stung) return;
        this.effectState.stung = true;
        this.damage(source.baseMaxhp / 3, source, target, this.dex.conditions.get('spikes'));
    },
    onResidual(pokemon) {
        pokemon.removeVolatile('guardianspikes');
    }
}
