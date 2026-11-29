export function FlyArt({ boss = false, className = '' }: { boss?: boolean; className?: string }) {
  return <svg className={className} viewBox="0 0 300 260" fill="none" aria-hidden="true">
    <ellipse cx="150" cy="237" rx="76" ry="12" fill="#000" opacity=".18"/>
    <path d="M124 161 76 195 54 193M123 179 94 219 71 224M178 160 221 196 245 193M179 180 207 220 230 224" stroke="#161d18" strokeWidth="11" strokeLinecap="round"/>
    <ellipse cx="97" cy="113" rx="38" ry="66" transform="rotate(-38 97 113)" fill={boss ? '#efada1' : '#e4f4d4'} stroke="#182019" strokeWidth="7"/>
    <ellipse cx="204" cy="113" rx="38" ry="66" transform="rotate(38 204 113)" fill={boss ? '#efada1' : '#e4f4d4'} stroke="#182019" strokeWidth="7"/>
    <path d="m71 65 47 90M226 65l-47 90" stroke={boss ? '#cc7c6b' : '#aabd9c'} strokeWidth="4"/>
    <ellipse cx="150" cy="167" rx="45" ry="58" fill={boss ? '#a84839' : '#485943'} stroke="#182019" strokeWidth="7"/>
    <path d="M113 177q37 20 74 0M119 198q31 18 62 0" stroke={boss ? '#77392d' : '#2c392a'} strokeWidth="8"/>
    <path d="m129 100-12-34m55 34 12-34" stroke="#182019" strokeWidth="7" strokeLinecap="round"/>
    <ellipse cx="150" cy="121" rx="49" ry="40" fill={boss ? '#c9654e' : '#596e4b'} stroke="#182019" strokeWidth="7"/>
    <ellipse cx="121" cy="116" rx="25" ry="30" fill={boss ? '#ffc477' : '#d7ed93'} stroke="#182019" strokeWidth="6"/>
    <ellipse cx="180" cy="116" rx="25" ry="30" fill={boss ? '#ffc477' : '#d7ed93'} stroke="#182019" strokeWidth="6"/>
    <ellipse cx="125" cy="118" rx="7" ry="14" fill="#182019"/><ellipse cx="176" cy="118" rx="7" ry="14" fill="#182019"/>
    <path d="M142 146q8 7 16 0" stroke="#182019" strokeWidth="5" strokeLinecap="round"/>
    {boss && <path d="m113 69-10-35 32 15 16-31 16 31 33-15-10 35z" fill="#e8b557" stroke="#182019" strokeWidth="6"/>}
  </svg>;
}
