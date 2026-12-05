//! GPU time per video frame from mpv's `vo-passes`, for the stats overlay.

use serde::Deserialize;

#[derive(Deserialize)]
struct Passes {
    #[serde(default)]
    fresh: Vec<Pass>,
}

#[derive(Deserialize)]
struct Pass {
    avg: u64,
}

/// Milliseconds the GPU spends drawing a newly decoded frame, summed over its
/// passes. None when mpv has no timings: GPUs without timer queries report zero.
pub(crate) fn fresh_frame_millis(json: &str) -> Option<f64> {
    let passes: Passes = serde_json::from_str(json).ok()?;
    let nanos: u64 = passes.fresh.iter().map(|p| p.avg).sum();
    (nanos > 0).then(|| nanos as f64 / 1_000_000.0)
}

#[cfg(test)]
mod tests {
    use super::fresh_frame_millis;

    #[test]
    fn sums_the_average_time_of_each_fresh_pass() {
        let json = r#"{"fresh":[{"desc":"upload","last":900000,"avg":1000000,"peak":2000000,"count":4,"samples":[]},
            {"desc":"FSR (EASU)","last":2600000,"avg":2500000,"peak":3000000,"count":4,"samples":[]}],
            "redraw":[{"desc":"osd","last":100000,"avg":100000,"peak":100000,"count":1,"samples":[]}]}"#;
        assert_eq!(fresh_frame_millis(json), Some(3.5));
    }

    #[test]
    fn no_timings_means_unknown() {
        assert_eq!(fresh_frame_millis(r#"{"fresh":[],"redraw":[]}"#), None);
        assert_eq!(
            fresh_frame_millis(r#"{"fresh":[{"desc":"scale","last":0,"avg":0,"peak":0,"count":0,"samples":[]}]}"#),
            None
        );
        assert_eq!(fresh_frame_millis("not json"), None);
    }
}
