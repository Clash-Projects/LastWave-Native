import { useMemo, useState } from "react";
import {
  Activity, Album, ArrowLeft, ArrowRight, AudioLines, ChevronDown, CircleHelp,
  Clock3, Compass, Disc3, Download, Heart, Home, Library, ListMusic, LogIn,
  Menu, MoreHorizontal, Music2, Pause, Play, Plus, Search, Settings, SkipBack,
  SkipForward, SlidersHorizontal, Sparkles, Volume2, VolumeX, X
} from "lucide-react";

type Track = { title: string; artist: string; cover: string; duration: string };
type Page = "Home" | "Search" | "Your Library" | "Discover" | "Stats" | "Settings";

const tracks: Track[] = [
  { title: "Midnight City", artist: "M83", cover: "https://images.unsplash.com/photo-1519608487953-e999c86e7455?w=600&q=85", duration: "4:03" },
  { title: "Afterglow", artist: "The Night Café", cover: "https://images.unsplash.com/photo-1470252649378-9c29740c9fa8?w=600&q=85", duration: "3:42" },
  { title: "Ocean Eyes", artist: "Billie Eilish", cover: "https://images.unsplash.com/photo-1500375592092-40eb2168fd21?w=600&q=85", duration: "3:20" },
  { title: "Space Song", artist: "Beach House", cover: "https://images.unsplash.com/photo-1462331940025-496dfbfc7564?w=600&q=85", duration: "5:20" },
  { title: "Golden", artist: "Harry Styles", cover: "https://images.unsplash.com/photo-1470770841072-f978cf4d019e?w=600&q=85", duration: "3:28" },
  { title: "Sunset Lover", artist: "Petit Biscuit", cover: "https://images.unsplash.com/photo-1500530855697-b586d89ba3ee?w=600&q=85", duration: "3:57" }
];
const mixes = [
  { title: "Night drive", sub: "A soundtrack for the road after dark", cover: "https://images.unsplash.com/photo-1519608487953-e999c86e7455?w=700&q=85" },
  { title: "Soft focus", sub: "Slow down and find your flow", cover: "https://images.unsplash.com/photo-1470252649378-9c29740c9fa8?w=700&q=85" },
  { title: "Deep blue", sub: "Drift into something new", cover: "https://images.unsplash.com/photo-1500375592092-40eb2168fd21?w=700&q=85" },
  { title: "The unknown", sub: "Explore beyond the familiar", cover: "https://images.unsplash.com/photo-1462331940025-496dfbfc7564?w=700&q=85" }
];

function App() {
  const [page, setPage] = useState<Page>("Home");
  const [query, setQuery] = useState("");
  const [playing, setPlaying] = useState(false);
  const [current, setCurrent] = useState(0);
  const [liked, setLiked] = useState<string[]>([]);
  const [volume, setVolume] = useState(72);
  const [mobileMenu, setMobileMenu] = useState(false);
  const [showLogin, setShowLogin] = useState(false);
  const filtered = useMemo(() => tracks.filter(t => (t.title + " " + t.artist).toLowerCase().includes(query.toLowerCase())), [query]);
  const playTrack = (i: number) => { setCurrent(i); setPlaying(true); };
  const toggleLike = (name: string) => setLiked(old => old.includes(name) ? old.filter(x => x !== name) : [...old, name]);
  const nav = (item: Page) => { setPage(item); setMobileMenu(false); };

  return <div className="app-shell">
    <aside className={`sidebar ${mobileMenu ? "sidebar-open" : ""}`}>
      <div className="brand"><span className="brand-mark"><AudioLines size={23}/></span><span>artify</span><button className="icon-btn mobile-close" onClick={() => setMobileMenu(false)} aria-label="Close menu"><X/></button></div>
      <div className="nav-group"><p className="nav-caption">MENU</p>
        {([{name:"Home",icon:Home},{name:"Search",icon:Search},{name:"Your Library",icon:Library},{name:"Discover",icon:Compass},{name:"Stats",icon:Activity}] as const).map(({name,icon:Icon}) =>
          <button key={name} className={`nav-link ${page===name?"active":""}`} onClick={() => nav(name)}><Icon size={19}/><span>{name}</span></button>)}
      </div>
      <div className="sidebar-divider"/>
      <div className="nav-group"><p className="nav-caption">YOUR COLLECTION</p>
        <button className="nav-link" onClick={() => nav("Your Library")}><Heart size={19}/><span>Liked songs</span></button>
        <button className="nav-link" onClick={() => nav("Your Library")}><Clock3 size={19}/><span>Recently played</span></button>
        <button className="nav-link" onClick={() => nav("Your Library")}><Plus size={19}/><span>Create playlist</span></button>
      </div>
      <div className="sidebar-bottom"><div className="sidebar-note"><Sparkles size={17}/><span>Your sound, your space.</span></div><button className="nav-link" onClick={() => nav("Settings")}><Settings size={19}/><span>Settings</span></button><button className="nav-link" onClick={() => setShowLogin(true)}><LogIn size={19}/><span>Sign in</span></button></div>
    </aside>
    {mobileMenu && <button className="scrim" onClick={() => setMobileMenu(false)} aria-label="Close navigation"/>}
    <main className="main-area">
      <header className="topbar"><button className="icon-btn menu-trigger" onClick={() => setMobileMenu(true)} aria-label="Open menu"><Menu/></button><div className="history-controls"><button className="icon-btn" onClick={() => nav("Home")} aria-label="Back home"><ArrowLeft/></button><button className="icon-btn" onClick={() => nav("Discover")} aria-label="Explore"><ArrowRight/></button></div>
        <div className="topbar-search"><Search size={17}/><input value={query} onChange={e => {setQuery(e.target.value); if(e.target.value) setPage("Search");}} placeholder="What do you want to listen to?"/><kbd>⌘ K</kbd></div>
        <button className="help-btn" onClick={() => nav("Settings")}><CircleHelp size={17}/></button><button className="profile-btn" onClick={() => setShowLogin(true)}>Sign in</button>
      </header>
      <section className="content">
        {page === "Home" && <><div className="greeting"><div><span className="eyebrow">YOUR MUSIC, YOUR MOMENT</span><h1>Good music.<br/><em>Great feeling.</em></h1><p>Find the sound that feels like you.</p></div><div className="hero-orb"><div className="orb-ring ring-one"/><div className="orb-ring ring-two"/><AudioLines size={62}/></div></div>
          <div className="section-heading"><div><span className="eyebrow">MADE FOR YOUR MOOD</span><h2>Featured mixes</h2></div><button className="text-action" onClick={() => nav("Discover")}>Explore all <ArrowRight size={16}/></button></div>
          <div className="mix-grid">{mixes.map((m,i)=><button className="mix-card" key={m.title} onClick={() => playTrack(i%tracks.length)}><img src={m.cover} alt=""/><span className="mix-play"><Play fill="currentColor" size={17}/></span><strong>{m.title}</strong><small>{m.sub}</small></button>)}</div>
          <TrackSection title="Recently played" tracks={tracks.slice(0,4)} current={current} playing={playing} liked={liked} onPlay={playTrack} onLike={toggleLike}/>
          <TrackSection title="Made for you" tracks={tracks.slice(2)} current={current} playing={playing} liked={liked} onPlay={playTrack} onLike={toggleLike}/>
        </>}
        {page === "Search" && <><div className="page-title"><span className="eyebrow">FIND YOUR NEXT FAVORITE</span><h1>Search</h1><p>Search songs, artists, albums and playlists.</p></div><div className="search-large"><Search/><input autoFocus value={query} onChange={e=>setQuery(e.target.value)} placeholder="What do you want to play?"/><SlidersHorizontal size={19}/></div><TrackSection title={query ? "Search results" : "Popular right now"} tracks={filtered} current={current} playing={playing} liked={liked} onPlay={playTrack} onLike={toggleLike}/></>}
        {page === "Your Library" && <><div className="page-title"><span className="eyebrow">YOUR PERSONAL COLLECTION</span><h1>Your Library</h1><p>Your saved music and playlists, all in one place.</p></div><div className="filter-row"><button className="filter-chip selected">All</button><button className="filter-chip">Playlists</button><button className="filter-chip">Artists</button><button className="filter-chip">Albums</button></div><TrackSection title="Liked songs" tracks={tracks.filter(t=>liked.includes(t.title))} current={current} playing={playing} liked={liked} onPlay={playTrack} onLike={toggleLike}/><TrackSection title="Recently played" tracks={tracks.slice(0,4)} current={current} playing={playing} liked={liked} onPlay={playTrack} onLike={toggleLike}/></>}
        {page === "Discover" && <><div className="page-title"><span className="eyebrow">FOLLOW THE SOUND</span><h1>Discover</h1><p>Fresh paths, new favorites and sounds worth finding.</p></div><div className="mix-grid discover-grid">{mixes.map((m,i)=><button className="mix-card" key={m.title} onClick={() => playTrack(i)}><img src={m.cover} alt=""/><span className="mix-play"><Play fill="currentColor" size={17}/></span><strong>{m.title}</strong><small>{m.sub}</small></button>)}</div><TrackSection title="Trending tracks" tracks={tracks} current={current} playing={playing} liked={liked} onPlay={playTrack} onLike={toggleLike}/></>}
        {page === "Stats" && <><div className="page-title"><span className="eyebrow">YOUR LISTENING JOURNEY</span><h1>Your stats</h1><p>Your listening insights will appear as your Artify library grows.</p></div><div className="stats-grid"><div className="stat-card"><span>Tracks played</span><strong>—</strong><small>Listening history connection pending</small></div><div className="stat-card"><span>Top artist</span><strong>—</strong><small>Your most-played artist</small></div><div className="stat-card"><span>Listening time</span><strong>—</strong><small>Total time spent listening</small></div></div></>}
        {page === "Settings" && <><div className="page-title"><span className="eyebrow">MAKE IT YOURS</span><h1>Settings</h1><p>Manage your Artify experience.</p></div><div className="settings-list"><div><span><strong>Appearance</strong><small>Theme preferences will sync when account settings are connected.</small></span><ChevronDown/></div><div><span><strong>Playback</strong><small>Audio quality and playback preferences.</small></span><ChevronDown/></div><div><span><strong>Connected accounts</strong><small>Google and Discord account connections.</small></span><ChevronDown/></div><div><span><strong>Downloads</strong><small>Offline music library support is part of the app experience.</small></span><Download/></div></div></>}
      </section>
    </main>
    <footer className="player-bar"><div className="now-playing"><img src={tracks[current].cover} alt=""/><div><strong>{tracks[current].title}</strong><small>{tracks[current].artist}</small></div><button className={`icon-btn like-btn ${liked.includes(tracks[current].title)?"liked":""}`} onClick={() => toggleLike(tracks[current].title)} aria-label="Like track"><Heart size={17} fill={liked.includes(tracks[current].title)?"currentColor":"none"}/></button></div><div className="player-center"><div className="player-controls"><button className="icon-btn" onClick={() => playTrack((current+tracks.length-1)%tracks.length)} aria-label="Previous"><SkipBack size={18}/></button><button className="play-button" onClick={() => setPlaying(!playing)} aria-label={playing?"Pause":"Play"}>{playing?<Pause fill="currentColor" size={18}/>:<Play fill="currentColor" size={18}/>}</button><button className="icon-btn" onClick={() => playTrack((current+1)%tracks.length)} aria-label="Next"><SkipForward size={18}/></button></div><div className="progress-row"><span>1:24</span><div className="progress"><span/></div><span>{tracks[current].duration}</span></div></div><div className="player-extra"><ListMusic size={18}/><div className="volume-control">{volume===0?<VolumeX size={17}/>:<Volume2 size={17}/>}<input type="range" min="0" max="100" value={volume} onChange={e=>setVolume(Number(e.target.value))} aria-label="Volume"/></div><MoreHorizontal size={19}/></div></footer>
    {showLogin && <div className="modal-backdrop" onClick={() => setShowLogin(false)}><div className="login-modal" onClick={e=>e.stopPropagation()}><button className="modal-close icon-btn" onClick={()=>setShowLogin(false)} aria-label="Close"><X/></button><span className="brand-mark modal-mark"><AudioLines size={25}/></span><span className="eyebrow">WELCOME TO ARTIFY</span><h2>Your music starts here.</h2><p>Sign in to bring your music experience together across devices.</p><button className="oauth-button google" onClick={()=>window.location.assign("/api/auth/google")}><span className="google-g">G</span>Continue with Google</button><button className="oauth-button discord" onClick={()=>window.location.assign("/api/auth/discord")}><span className="discord-mark">◈</span>Continue with Discord</button><small className="oauth-note">Secure sign-in · Your account stays yours</small></div></div>}
  </div>;
}

function TrackSection({title,tracks:items,current,playing,liked,onPlay,onLike}:{title:string;tracks:Track[];current:number;playing:boolean;liked:string[];onPlay:(i:number)=>void;onLike:(name:string)=>void}) {
  return <section className="track-section"><div className="section-heading"><h2>{title}</h2><button className="text-action">See all <ArrowRight size={16}/></button></div>{items.length===0?<p className="empty-state">Nothing here yet. Save a track to start building your collection.</p>:<div className="track-list">{items.map((t,i)=><div className="track-row" key={t.title} onDoubleClick={()=>onPlay(i)}><button className="track-art" onClick={()=>onPlay(i)}><img src={t.cover} alt=""/><span><Play size={15} fill="currentColor"/></span></button><div className="track-meta" onClick={()=>onPlay(i)}><strong>{t.title}</strong><small>{t.artist}</small></div><button className={`icon-btn track-like ${liked.includes(t.title)?"liked":""}`} onClick={()=>onLike(t.title)} aria-label="Like"><Heart size={16} fill={liked.includes(t.title)?"currentColor":"none"}/></button><span className="track-duration">{t.duration}</span><button className="icon-btn track-more" aria-label="More options"><MoreHorizontal size={18}/></button></div>)}</div>}</section>;
}

export default App;