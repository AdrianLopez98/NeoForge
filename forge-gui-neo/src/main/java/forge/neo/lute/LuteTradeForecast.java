package forge.neo.lute;

import java.util.List;

/** Small-sample calibration. Scores are heuristic deck-descriptor units,
 * not probabilities. A native veto is evidence about the sampled rebuilds,
 * never permission to inspect or reject the real random receipt. */
final class LuteTradeForecast {
    private LuteTradeForecast(){}
    static final double EPS=1e-6;
    record Observation(double screened,double utility,double weight){}
    record Estimate(double gain,double nativeMean,double samplePrior,String reason){
        boolean usable(){return gain>EPS;}
    }
    static Estimate estimate(double prior,boolean exact,int planned,List<Observation> observations,
                             boolean anyMeasured,boolean onlyOffPalette){
        if(observations.isEmpty()){
            // A measured competing order may not be bypassed by choosing an
            // untested positive prior. When native evaluation is unavailable
            // altogether, preserve a bounded, pure off-palette fallback.
            // This includes unsupported deck sizes and exhausted round caps.
            return !anyMeasured&&onlyOffPalette
                    ?new Estimate(prior*.5,0,0,"screen-only")
                    :new Estimate(0,0,0,"unmeasured-hold");
        }
        double weight=observations.stream().mapToDouble(Observation::weight).sum();
        double mean=observations.stream().mapToDouble(o->o.utility()*o.weight()).sum()/weight;
        double sampledPrior=observations.stream().mapToDouble(o->o.screened()*o.weight()).sum()/weight;
        // A negative signed mean or no useful native improvement is not
        // repairable by averaging against a large positive prior.
        if(mean<=EPS){
            // A partial sample containing only screen-predicted misses is
            // not evidence against unsampled attractive cards. Never
            // override a measured negative or exhaustive zero result.
            if(mean>=-EPS&&sampledPrior<=EPS&&(!exact||observations.size()<planned)&&prior>EPS)
                return new Estimate(.5*prior,mean,sampledPrior,"sampled-misses");
            return new Estimate(Math.min(0,mean),mean,sampledPrior,"native-hold");
        }
        // All possible one-card outcomes measured: trust the name-first
        // weighted native estimate, not the cheap one-card approximation.
        if(exact&&observations.size()==planned)return new Estimate(mean,mean,sampledPrior,"exact-native");
        // Incomplete samples are not exhaustive. If the sampled cards did
        // worse than their own screen scores, shrink the global prior
        // accordingly, without extrapolating a lucky sample upward.
        double calibrated=sampledPrior>EPS?prior*Math.min(1,mean/sampledPrior):prior;
        double gain=Math.min(prior,.5*mean+.5*calibrated);
        return new Estimate(gain,mean,sampledPrior,"sampled-native");
    }
    record StratumObservation(double screened,double groupMean,double utility,double weight,boolean exact){}
    /** Assign the native check only the probability mass of its own outcome
     * group. Unchecked groups receive a discounted screen estimate, never
     * the full native value of a deliberately selected attractive receipt. */
    static Estimate portfolio(double prior,List<StratumObservation> observed,boolean anyMeasured,boolean onlyOffPalette){
        if(observed.isEmpty())return !anyMeasured&&onlyOffPalette
                ?new Estimate(prior*.40,0,0,"portfolio-screen")
                :new Estimate(0,0,0,"portfolio-unmeasured");
        double measured=0,checkedPrior=0,checkedUtility=0,nativeMean=0,representativePrior=0;
        boolean positive=false;
        for(var o:observed){
            measured+=o.weight();checkedPrior+=o.groupMean()*o.weight();
            nativeMean+=o.utility()*o.weight();representativePrior+=o.screened()*o.weight();
            double v=o.utility();
            if(!o.exact()&&v>EPS)v=o.screened()>EPS?o.groupMean()*Math.min(1,v/o.screened()):Math.min(o.groupMean(),v);
            if(v>EPS)positive=true;
            checkedUtility+=v*o.weight();
        }
        double remainder=measured>=1-1e-7?0:Math.max(0,prior-checkedPrior);
        // Conservative when the sampled promising region failed. A real
        // native decline still contributes a negative expected cost.
        double discount=positive?.65:onlyOffPalette?.30:.15;
        return new Estimate(checkedUtility+discount*remainder,nativeMean/Math.max(measured,EPS),
                representativePrior/Math.max(measured,EPS),measured>=1-1e-7?"portfolio-covered":"portfolio-stratified");
    }
}
