// Pure, reversible scroll mapping shared by the 3D stage and its captions.
const clamp = (value, min = 0, max = 1) => Math.min(max, Math.max(min, value));
const smooth = amount => amount * amount * (3 - 2 * amount);
const mix = (start, end, amount) => start + (end - start) * amount;

// Hold each product beat long enough to read before moving the camera.
export const storyStops = Object.freeze([0, 0.50, 1]);
const poses = Object.freeze([
  Object.freeze({ yaw: -0.44, pitch: 0.095, lift: -0.10, distance: 7.8 }),
  Object.freeze({ yaw: 0.02, pitch: 0.014, lift: 0.02, distance: 6.75 }),
  Object.freeze({ yaw: 0.30, pitch: -0.045, lift: 0.12, distance: 7.15 }),
]);
export function storyProgress(stageTop, sectionHeight, viewportHeight, stickyTop = 0) {
  if (![stageTop, sectionHeight, viewportHeight, stickyTop].every(Number.isFinite)) return 0;
  const travel = sectionHeight - viewportHeight + stickyTop;
  return travel > 0 ? clamp((stickyTop - stageTop) / travel) : 0;
}
export function storyPose(progress) {
  const p = Number.isFinite(progress) ? clamp(progress) : 0;
  const second = p >= 0.5;
  const start = second ? poses[1] : poses[0], end = second ? poses[2] : poses[1];
  const motion = smooth(clamp((p - (second ? 0.59 : 0.15)) / (second ? 0.29 : 0.24)));
  const cross = smooth(clamp((p - (second ? 0.66 : 0.26)) / 0.105));
  const weights = second ? [0, 1 - cross, cross] : [1 - cross, cross, 0];
  return { yaw: mix(start.yaw, end.yaw, motion), pitch: mix(start.pitch, end.pitch, motion),
    lift: mix(start.lift, end.lift, motion), distance: mix(start.distance, end.distance, motion),
    weights, scene: weights.indexOf(Math.max(...weights)) };
}
