import { FightPhase, isBrunoActive } from '../protocol.mjs';

/** Fill a reused focus with the displayed position of an active boss. */
export function primaryCameraTarget(frame, target) {
  target.x = frame.bossX; target.y = frame.bossY;
}

export function timurCameraTarget(frame, target) {
  const { world, alpha } = frame, bruno = world.bruno;
  if (bruno.hp > 0 && isBrunoActive(bruno.phase)
    && (world.fightPhase !== FightPhase.final || world.bossHp <= 0)) {
    const previous = world.previousBruno;
    const blend = isBrunoActive(previous.phase) ? alpha : 1;
    target.x = previous.x + (bruno.x - previous.x) * blend;
    target.y = previous.y + (bruno.y - previous.y) * blend;
  } else primaryCameraTarget(frame, target);
}

export function mentorCameraTarget(frame, target) {
  const assistant = frame.world.mentor;
  if (frame.world.bossHp <= 0 && assistant?.phase > 0 && assistant.assistantHp > 0) {
    target.x = assistant.assistantX; target.y = assistant.assistantY;
  } else primaryCameraTarget(frame, target);
}
