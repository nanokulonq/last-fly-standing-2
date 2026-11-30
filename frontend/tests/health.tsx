import { createRoot } from 'react-dom/client';
import { Application, Sprite } from 'pixi.js';
import { HealthHearts } from '../src/HealthHearts';
import { PlayerHealth, heartTextures } from '../src/PlayerHealth';
import '../src/style.css';

const cases = [[10,10],[7,10],[1,1],[9,9],[0,10],[12,14],[3,14],[0,14]];
createRoot(document.getElementById('root')!).render(<>{cases.map(([hp,maxHp]) => <div className="sample" key={`${hp}/${maxHp}`}>
  <span>{hp}/{maxHp} HP</span><HealthHearts hp={hp} maxHp={maxHp}/>
</div>)}</>);
const app = new Application();
await app.init({ width: 400, height: 400, background: '#160e0a', antialias: true, resolution: 2, preference: 'webgl' });
document.getElementById('canvas')!.appendChild(app.canvas);
for (const [i,[hp,maxHp]] of cases.entries()) {
  const health = new PlayerHealth(); health.update(hp,maxHp); health.position.set(200,i*50+15); app.stage.addChild(health);
}
document.getElementById('verify')!.onclick = () => {
  const textures = heartTextures(); let ownedTexturesDestroyed = true, noReallocation = true;
  for (let round=0;round<100;round++) {
    const health = new PlayerHealth();
    const owned = health.children.slice(0,5).map(root => (root.children[1] as Sprite).texture);
    for (const [hp,maxHp] of [...cases,[.5,2],[1000000,1000000]]) health.update(hp,maxHp);
    noReallocation &&= owned.every((texture,i) => texture === (health.children[i].children[1] as Sprite).texture);
    health.destroy({ children: true, texture: false });
    ownedTexturesDestroyed &&= owned.every(texture => texture.destroyed);
  }
  const cachedAtlasSurvived = heartTextures() === textures && !textures.full.destroyed && !textures.empty.destroyed;
  document.getElementById('result')!.textContent = JSON.stringify({ passed: ownedTexturesDestroyed && noReallocation && cachedAtlasSurvived,
    ownedTexturesDestroyed, noReallocation, cachedAtlasSurvived },null,2);
};
document.getElementById('result')!.textContent = 'Ready. Full, half, odd maximum, dead and numeric cases use production components.';
