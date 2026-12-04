import { create } from 'zustand';
import { useAuth } from './auth';
import { achievements } from './metaProgress.mjs';
type Notices = { owner: number; pending: string[] };
export const achievementNotices = create<Notices>(() => ({ owner: 0, pending: [] }));
export function notifyAchievements(ids: string[]) {
  const owner = useAuth.getState().user?.id ?? 0;
  if (!owner) return;
  achievementNotices.setState(s => ({ owner, pending: [...new Set([...(s.owner === owner ? s.pending : []), ...ids.filter(id => achievements.some(a => a.id === id))])].slice(0, achievements.length) }));
}
