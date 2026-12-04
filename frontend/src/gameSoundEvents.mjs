import { BrunoPhase, isCutscene } from './protocol.mjs';
import { bossHurtSounds, shotSounds } from './soundCatalog.mjs';

/** Only accepted server frames enter here; no render queue or mutable world is consumed. */
export function createGameSoundEvents(audio) {
  let volleyAttack = 0, tongueAttack = 0, suppressTongue = false, previousTick = -1;

  function receive(frame, localId, baseline, encounter) {
    const listener = frame.actors.find(actor => actor.id === localId);
    const listenerX = listener?.x ?? frame.bossX, listenerY = listener?.y ?? frame.bossY;
    const event = (type, x, y, own = false) => ({ type, own, x, y, listenerX, listenerY });
    for (const own of [true, false]) for (const hit of frame.playerHits) {
      if (hit.tick <= baseline || (hit.player === localId) !== own) continue;
      if (!frame.actors.some(actor => actor.id === hit.player)) continue;
      audio.enqueue(event('playerHurt', hit.x, hit.y, own));
    }
    for (const hit of frame.impacts) {
      if (hit.tick > baseline && hit.damage > 0) audio.enqueue(event(bossHurtSounds[hit.boss], hit.x, hit.y));
    }
    for (const own of [true, false]) for (const shot of frame.spawned) {
      if (shot.team || shot.born <= Math.max(baseline, previousTick) || (shot.owner === localId) !== own) continue;
      const type = shotSounds[shot.kind];
      if (type) audio.enqueue(event(type, shot.x, shot.y, own));
    }

    const fighting = frame.state === 1 && encounter === 'TIMUR' && !isCutscene(frame.bruno.phase, frame.fightPhase);
    const { tongue, bruno } = frame;
    // A snapshot can resume an ongoing loop, but never replay the start of an old tongue strike.
    if ((suppressTongue || frame.tick === baseline) && tongue.phase >= 2) tongueAttack = tongue.attackId;
    const tongues = frame.timurAttacks?.tongues ?? [];
    if (suppressTongue || frame.tick === baseline) for (const t of tongues) if (t.phase >= 2) volleyAttack = Math.max(volleyAttack, t.attackId);
    if (fighting && tongues.some(t => (t.phase === 2 || t.phase === 3) && t.attackId > volleyAttack)) {
      volleyAttack = Math.max(...tongues.map(t => t.attackId));
      audio.enqueue(event('timurTongue', frame.bossX, frame.bossY));
    }
    suppressTongue = false;
    if (fighting && (tongue.phase === 2 || tongue.phase === 3) && tongue.attackId > tongueAttack) {
      tongueAttack = tongue.attackId;
      audio.enqueue(event('timurTongue', frame.bossX, frame.bossY));
    }
    const mentor = frame.mentor, mentorFiring = frame.state === 1 && mentor?.phase === 4;
    const mentorLaser = mentorFiring && frame.bossHp > 0 && mentor.mentorEyes.phase === 2 ?
      { ...event('brunoLaser', frame.bossX, frame.bossY), elapsed: mentor.mentorEyes.time } : mentorFiring && mentor.assistantHp > 0 && mentor.assistantEyes.phase === 2 ?
      { ...event('brunoLaser', mentor.assistantX, mentor.assistantY), elapsed: mentor.assistantEyes.time } : null;
    const spin = frame.timurAttacks?.spin;
    const spinLaser = fighting && bruno.hp > 0 && spin?.phase === 2 ? { ...event('brunoLaser', bruno.x, bruno.y), elapsed: spin.time } : null;
    audio.setLoop('brunoLaser', mentorLaser ?? spinLaser ?? (fighting && bruno.hp > 0 && bruno.phase === BrunoPhase.firing
      ? { ...event('brunoLaser', bruno.x, bruno.y), elapsed: bruno.time } : null));
    previousTick = frame.tick;
  }

  return { receive, reset: () => { volleyAttack = tongueAttack = 0; suppressTongue = false; previousTick = -1; }, suspend: () => { suppressTongue = true; } };
}
