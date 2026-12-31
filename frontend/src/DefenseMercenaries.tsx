import { useEffect, useRef } from 'react';
import { t } from './i18n.mjs';
import { contracts, formatAmount, isMercenary, itemArt, mercenaries, type DefenseRoom, type ItemAim } from './defense';
import { send } from './store';

type Area = DefenseRoom['areas'][number];
type Player = DefenseRoom['players'][number];

export function Tapes({ amount }: { amount: number }) {
  return <span className="td-tapes" title={t('Team fly tapes')}>
    <img alt={t('Fly tapes')} src="/assets/flypaper.svg"/>{amount}/500
  </span>;
}

export function MercenaryList({ balance, shop }: { balance: DefenseRoom['rules']['balance'];
  shop?: { room: DefenseRoom; me: Player } }) {
  const full = shop && !shop.me.inventory.includes(null);
  return <>
    <p>{t('Your team earns 50 tapes per wave, 20 for clearing first and 10 for taking no door damage. The team can hold 500 tapes.')}</p>
    <p>{t('From wave 5, buy a contract and activate it to pick an enemy entrance for the next wave. Each arena can receive up to three mercenaries, then skips a wave. Mercenaries from the same entrance arrive 3 seconds apart. They give no gold, ignore mutations and do not count toward clearing the wave.')}</p>
    {full && <p role="status">{t('No free slots')}</p>}
    <div className="td-contracts">
      {contracts.map(item => {
        const { name, cost, skill } = mercenaries[item];
        const stats = balance.mercenaries[item];
        const price = <>{cost} <img src="/assets/flypaper.svg" alt={t('Fly tapes')}/></>;
        return <article key={item} data-legend={item === 'ZHUKOV'}>
          <img src={itemArt(item)} alt=""/>
          <div><strong>{t(name)}</strong>
            <small>HP ×{formatAmount(stats.hpMultiplier)} · {t('Speed')} {formatAmount(stats.speed)}</small>
            <small>{t(skill)}</small>
          </div>
          {shop ? <button className="secondary" disabled={full || shop.room.wave < 5 || shop.room.areas[shop.me.team].tapes < cost}
            aria-label={t(name) + ' · ' + cost + ' · ' + t('Fly tapes')}
            onClick={() => send({ type: 'buyMercenary', item, epoch: shop.room.epoch })}>{price}</button> : <b>{price}</b>}
        </article>;
      })}
    </div>
  </>;
}

const entrance = (route: number) => route ? t('Right entrance') : t('Left entrance');

export function Incoming({ area, wave }: { area: Area; wave: number }) {
  if (!area.incoming?.length) return null;
  return <div role="status" className="td-incoming">
    <strong>{t('Incoming mercenaries')} · {wave}</strong>
    {area.incoming.map(({ route, item }, i) => <div key={i}>
      {route ? '→' : '←'} {t(mercenaries[item].name)} · {entrance(route)}
    </div>)}
  </div>;
}

export function MercenaryPicker({ room, me, aim, cancel }: {
  room: DefenseRoom; me: Player; aim: ItemAim; cancel: () => void;
}) {
  const dialog = useRef<HTMLDialogElement>(null);
  useEffect(() => { dialog.current?.showModal(); }, []);
  const wave = useRef(room.wave + 1).current;
  useEffect(() => { if (wave <= room.wave) cancel(); }, [room.wave, wave, cancel]);
  const opponents = room.areas.flatMap((area, team) => area.hp > 0 && team !== me.team ? [team] : []);
  return <dialog ref={dialog} className="td-dispatch panel" aria-label={t('Choose an enemy arena')}
    onCancel={cancel} onContextMenu={e => { e.preventDefault(); cancel(); }}>
    <div className="td-shop-title">
      <img width="42" height="48" src={itemArt(aim.item)} alt=""/>
      <h2>{t('Choose an enemy arena')}</h2>
      <button className="text-button" aria-label={t('Close')} onClick={cancel}>✕</button>
    </div>
    <strong>{t('Next wave')} · {wave}</strong>
    {isMercenary(aim.item) && <p>{t(mercenaries[aim.item].name)}</p>}
    {opponents.map(team => {
      const area = room.areas[team], orders = area.incoming ?? [];
      const duplicate = aim.item === 'ZHUKOV' && orders.some(o => o.item === 'ZHUKOV');
      return <section key={team}>
        <b>{t`Team ${team + 1}`} · {room.players.filter(p => p.team === team).map(p => p.name).join(' + ')}</b>
        <strong>{orders.length}/3</strong>
        <div>{[0, 1].map(route => <button key={route} className="secondary"
          disabled={!area.mercenaryOpen || duplicate || orders.length >= 3} onClick={() => {
            send({ type: 'sendMercenary', epoch: room.epoch, team, route, wave, ...aim });
            cancel();
          }}>{entrance(route)}</button>)}</div>
        {duplicate ? <small>{t('Director already sent')}</small> :
          !area.mercenaryOpen && orders.length < 3 && <small>{t('Protected this wave')}</small>}
      </section>;
    })}
    {!opponents.length && <p>{t('No eligible enemy arenas')}</p>}
    <button className="text-button" onClick={cancel}>{t('Cancel')}</button>
  </dialog>;
}
