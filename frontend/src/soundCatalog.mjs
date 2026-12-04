import { ProjectileStyle } from './projectiles.mjs';

const root = '/assets/sfx/';
const files = (prefix, count) => Array.from({ length: count }, (_, i) => `${root}${prefix}-${i + 1}.wav`);
const define = (files, options = {}) => Object.freeze({ files: Object.freeze(files), gain: 1, worldGain: .3,
  minInterval: .09, sampleInterval: .04, priority: 100, spatial: true, loop: false, ...options });
const timur = files('timur-hurt', 6);
const bossHurt = { worldGain: .45, minInterval: .24, priority: 70 };
const shot = { worldGain: .2, minInterval: .04, priority: 20 };

// New sounds declare files and playback policy here; the audio engine has no gameplay categories.
export const soundCatalog = Object.freeze({
  playerHurt: define(files('player-hurt', 1)),
  timurHurt: define(timur, bossHurt),
  brunoHurt: define([`${root}bruno-hurt.wav`], bossHurt),
  kirillHurt: define(timur, bossHurt),
  mentorHurt: define(files('mentor-hurt', 6), bossHurt),
  shotDefault: define([`${root}shot-default.wav`], shot),
  shotIce: define(files('shot-ice', 4), shot),
  shotVolt: define(files('shot-volt', 4), shot),
  brunoLaser: define([`${root}bruno-laser.wav`], { worldGain: .45, minInterval: 0, priority: 80, loop: true }),
  timurTongue: define([`${root}timur-tongue.wav`], { worldGain: .45, minInterval: .1, priority: 65 }),
});

export const shotSounds = Object.freeze({ [ProjectileStyle.ace]: 'shotDefault', [ProjectileStyle.queen]: 'shotDefault',
  [ProjectileStyle.ice]: 'shotIce', [ProjectileStyle.volt]: 'shotVolt', [ProjectileStyle.empoweredVolt]: 'shotVolt',
  [ProjectileStyle.slime]: 'shotDefault', [ProjectileStyle.snow]: 'shotIce', [ProjectileStyle.spore]: 'shotDefault', [ProjectileStyle.freezingRay]: 'shotIce' });
export const bossHurtSounds = Object.freeze(['timurHurt', 'brunoHurt', 'kirillHurt', 'mentorHurt', 'mentorHurt', 'timurHurt', 'timurHurt', 'timurHurt', 'timurHurt']);
