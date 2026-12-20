import {
  AlignLeft, ArrowLeft, BatteryFull, Check, ChevronLeft, Circle, Clock3, EllipsisVertical,
  FileText, Folder, Grid2x2, Image, List, Music, Pencil, Search, Signal, Trash2, Wifi,
} from 'lucide-react';

function TitleBar({ width, dark }: { width: number; dark?: boolean }) {
  return (
    <g fill={dark ? '#e5e7eb' : '#414348'}>
      <rect width={width} height="36" fill={dark ? '#292a30' : '#eeeef1'} />
      <rect x={width / 2 - 22} y="15" width="44" height="5" rx="2.5" opacity=".45" />
      <path d={`M${width - 99} 22h13m20 -10h12v12h-12z m33 0 12 12m0 -12 -12 12`} fill="none" stroke="currentColor" strokeWidth="1.7" />
    </g>
  );
}

const folders = ['Camera', 'Documents', 'Download', 'Pictures', 'Music', 'Recordings'];

export function Files() {
  return (
    <svg aria-hidden viewBox="0 0 490 270" preserveAspectRatio="none" color="#f3f4f7" fill="currentColor" fontSize="14">
      <rect width="490" height="270" fill="#191a20" />
      <TitleBar width={490} dark />
      <Folder x="14" y="8" size="19" fill="#ffbc37" color="#ffbc37" />
      <text x="42" y="23">My Files</text>
      <path d="M148 36V270" stroke="#323337" />
      <rect x="9" y="89" width="130" height="34" rx="16" fill="#373839" />
      {[Clock3, Folder, Image, Music, Trash2].map((Icon, i) => (
        <g key={i} transform={`translate(20 ${60 + i * 38})`} color={i === 1 ? '#ffbf58' : '#d4d5dd'}>
          <Icon size="16" />
          <text x="23" y="13">{['Recent files', 'My files', 'Images', 'Audio', 'Trash'][i]}</text>
        </g>
      ))}
      <text x="168" y="73" fontSize="18" fontWeight="600">Internal storage</text>
      <Search x="414" y="56" size="19" /><EllipsisVertical x="453" y="56" size="19" />
      {folders.map((name, i) => (
        <g key={name} transform={`translate(${211 + i % 3 * 105} ${100 + Math.floor(i / 3) * 83})`}>
          <path fill="#e88f0c" d="M-23 4q0-4 5-4h11l6 5h19q5 0 5 5v24h-46z" />
          <rect x="-23" y="7" width="46" height="29" rx="5" fill="#ffbf38" />
          <path stroke="#ffe491" d="M-20 8H20" />
          <text textAnchor="middle" y="57" fontSize="13">{name}</text>
        </g>
      ))}
    </svg>
  );
}

export function Notes() {
  return (
    <svg aria-hidden viewBox="0 0 394 270" preserveAspectRatio="none" color="#1a1b20" fill="currentColor" fontSize="14">
      <rect width="394" height="270" fill="#fdfdfd" />
      <TitleBar width={394} />
      <Pencil size="17" x="14" y="10" strokeWidth="3" color="#ed512b" />
      <text x="40" y="23">Samsung Notes</text>
      <ArrowLeft size="20" x="19" y="54" />
      <text x="56" y="72" fontWeight="600" fontSize="23" letterSpacing="-.8">Weekend in Seoul</text>
      <EllipsisVertical size="19" x="354" y="56" />
      <path d="M23 91H371" stroke="#e8e8ed" />
      {['Download offline maps', 'Book train tickets', 'Pack camera and lenses'].map((item, i) => (
        <g key={item} transform={`translate(26 ${115 + i * 34})`}>
          <rect width="17" height="17" rx="4" stroke={i ? '#aaa' : '#f45b34'} fill={i ? 'none' : '#f45b34'} strokeWidth="1.6" />
          {!i && <Check color="white" size="16" strokeWidth="3" />}
          <text x="30" y="14" fontSize="17" fill={i ? '#20212a' : '#777'} textDecoration={i ? 'none' : 'line-through'}>{item}</text>
        </g>
      ))}
      <g transform="translate(25 231)" color="#636369">
        <Pencil size="18" /><AlignLeft x="44" size="18" /><List x="88" size="18" />
        <Image x="132" size="18" />
      </g>
    </svg>
  );
}

export function Taskbar() {
  return (
    <svg viewBox="0 0 960 44" preserveAspectRatio="none" aria-hidden color="white" fill="white">
      <rect width="960" height="44" fill="#090b20" opacity=".87" />
      <Grid2x2 x="36" y="12" size="20" />
      <path d="M80 14v16m6-16v16m6-16v16" stroke="white" strokeWidth="2" />
      <Circle x="114" y="13" size="18" /><ChevronLeft x="149" y="11" size="22" />
      {[Folder, Pencil, Image, Music, FileText].map((Icon, i) => (
        <g key={i} transform={`translate(${376 + i * 44} 6)`}>
          <rect width="31" height="31" rx="11" fill={['#faac1b', '#ff5737', '#ed3975', '#7549eb', '#2285fd'][i]} />
          <Icon size="19" x="6" y="6" strokeWidth="2.4" />
          {i < 2 && <rect x="9" y="34" width="13" height="2" rx="1" />}
        </g>
      ))}
      <Wifi size="18" x="782" y="13" /><Signal size="18" x="805" y="12" />
      <BatteryFull size="21" x="830" y="12" />
      <text x="865" y="27" fontSize="15">10:24 AM</text>
    </svg>
  );
}
