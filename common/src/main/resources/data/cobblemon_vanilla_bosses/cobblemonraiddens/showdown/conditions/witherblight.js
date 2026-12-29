{
    name: 'witherblight',
    onResidual(pokemon) {
        for (const foe of pokemon.foes()) {
            if (foe.hp) this.damage(foe.baseMaxhp / 16, foe, pokemon, this.dex.conditions.get('curse'));
        }
    }
}
