import { t } from './i18n.mjs';
import { talentGroups, type TalentValues } from './defenseTalents';

export function TalentSettings({ saved }: { saved: TalentValues }) {
  return <div className="td-talent-settings">{Object.entries(talentGroups).map(([name, fields]) =>
    <section key={name}>
      <h3>{t(name)}</h3>
      <div>{fields.map(([key, label, min, max]) =>
        <label key={key}>{t(label)}
          <input type="number" name={'talent.' + key} min={min} max={max} required defaultValue={saved[key]}/>
        </label>)}</div>
    </section>)}</div>;
}

export function validateTalents(form: HTMLFormElement) {
  const field = (key: keyof TalentValues) => form.elements.namedItem('talent.' + key) as HTMLInputElement;
  const ordered = field('branchWave').valueAsNumber < field('pathWave').valueAsNumber &&
    field('pathWave').valueAsNumber < field('ultimateWave').valueAsNumber;
  field('branchWave').setCustomValidity(ordered ? '' : t('Unlock waves must increase.'));
  const sum = talentGroups['Lord of the Depths'].reduce((total, [key]) =>
    total + (key.endsWith('Chance') ? field(key).valueAsNumber : 0), 0);
  field('goldChance').setCustomValidity(sum === 100 ? '' : t('Catch chances must add up to 100%.'));
}
