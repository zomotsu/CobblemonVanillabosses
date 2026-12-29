{
    name: 'guardianfatigue',
    onFoeModifySpe(spe) {
        return this.chainModify(0.5);
    },
    onResidual(pokemon) {
        if (!this.effectState.rained) {
            this.effectState.rained = true;
            this.field.setWeather('raindance', pokemon);
        }
        if (this.field.weather === 'raindance') this.field.weatherState.duration = 0;
    }
}
