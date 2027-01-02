//! Android's boundary for Plex. Call synchronous exports from an I/O thread.

use std::sync::{Arc, LazyLock};

use tokio::runtime::{Builder, Runtime};
use tvdash_core::config::Units;
use tvdash_core::config::EventsConfig;
use tvdash_core::models::{LibrarySort, MediaItem, MediaKind};
use tvdash_events::scoreboard::fetch_scoreboard as fetch_sql_scoreboard;
use tvdash_media::plex::{
    DEFAULT_ACCOUNT_URL, PlexAccount, PlexClient, StreamRequestCaps,
};
use tvdash_media::{MediaError, MediaSource, PlayState};
use tvdash_widgets::{my_dashboard, nws, weather};

uniffi::setup_scaffolding!();

static RUNTIME: LazyLock<std::io::Result<Runtime>> = LazyLock::new(|| {
    Builder::new_multi_thread().worker_threads(2).enable_all().build()
});

fn runtime() -> Result<&'static Runtime, BridgeError> {
    RUNTIME.as_ref().map_err(|_| BridgeError::Unavailable)
}

#[derive(Debug, thiserror::Error, uniffi::Error)]
pub enum BridgeError {
    #[error("Plex credentials were rejected")]
    Unauthorized,
    #[error("Plex could not be reached")]
    Unreachable,
    #[error("The requested item was not found")]
    NotFound,
    #[error("Plex returned an unexpected result")]
    Unavailable,
}

impl From<MediaError> for BridgeError {
    fn from(error: MediaError) -> Self {
        // reqwest errors can carry URLs. Keep raw errors on the Rust side.
        match error {
            MediaError::Unauthorized => Self::Unauthorized,
            MediaError::Unreachable(_) => Self::Unreachable,
            MediaError::NotFound => Self::NotFound,
            _ => Self::Unavailable,
        }
    }
}

#[derive(uniffi::Record)]
pub struct LinkCode {
    pub id: u64,
    pub code: String,
    pub expires_in_seconds: u64,
}

#[derive(uniffi::Record)]
pub struct ContinueItem {
    pub id: String,
    pub kind: String,
    pub title: String,
    pub subtitle: Option<String>,
    pub episode_label: Option<String>,
    pub duration_ms: Option<u64>,
    pub resume_ms: u64,
    pub poster: Option<String>,
    pub backdrop: Option<String>,
}

#[derive(uniffi::Record)]
pub struct LibraryItem {
    pub id: String,
    pub kind: String,
    pub title: String,
    pub subtitle: Option<String>,
    pub episode_label: Option<String>,
    pub year: Option<u32>,
    pub duration_ms: Option<u64>,
    pub resume_ms: u64,
    pub poster: Option<String>,
    pub backdrop: Option<String>,
    pub summary: Option<String>,
    pub watched: bool,
}

#[derive(uniffi::Record)]
pub struct NewReleases {
    pub count: u32,
    pub newest: Option<LibraryItem>,
}

#[derive(uniffi::Record)]
pub struct LibrarySection {
    pub key: String,
    pub title: String,
    pub kind: String,
    pub item_count: u32,
}

#[derive(uniffi::Record)]
pub struct LetterCount {
    pub letter: String,
    pub count: u32,
}

#[derive(uniffi::Record)]
pub struct PersonRecord {
    pub name: String,
    pub role: String,
    pub thumb: Option<String>,
}

#[derive(uniffi::Record)]
pub struct MovieInfo {
    pub id: String,
    pub title: String,
    pub summary: String,
    pub year: Option<u32>,
    pub content_rating: Option<String>,
    pub audience_rating: Option<f32>,
    pub genres: Vec<String>,
    pub duration_ms: u64,
    pub resume_ms: u64,
    pub watched: bool,
    pub resolution: Option<String>,
    pub audio: Option<String>,
    pub cast: Vec<String>,
    pub people: Vec<PersonRecord>,
    pub collections: Vec<String>,
    pub poster: Option<String>,
    pub backdrop: Option<String>,
}

#[derive(uniffi::Record)]
pub struct SeasonRecord {
    pub id: String,
    pub index: u32,
    pub title: String,
    pub episode_count: u32,
    pub watched_count: u32,
    pub poster: Option<String>,
    pub summary: Option<String>,
}

#[derive(uniffi::Record)]
pub struct EpisodeRecord {
    pub id: String,
    pub index: u32,
    pub season_index: u32,
    pub title: String,
    pub summary: Option<String>,
    pub duration_ms: Option<u64>,
    pub resume_ms: u64,
    pub watched: bool,
    pub poster: Option<String>,
}

#[derive(uniffi::Record)]
pub struct CollectionRecord {
    pub id: String,
    pub title: String,
    pub item_count: u32,
    pub watched_count: u32,
    pub poster: Option<String>,
    pub summary: Option<String>,
    pub min_year: Option<i32>,
    pub max_year: Option<i32>,
}

#[derive(uniffi::Record)]
pub struct StreamCapabilities {
    pub video_codecs: Vec<String>,
    pub audio_codecs: Vec<String>,
    pub subtitle_codecs: Vec<String>,
    pub max_bitrate_kbps: Option<u32>,
    pub session_id: String,
    pub force_transcode: bool,
}

#[derive(uniffi::Record)]
pub struct StreamRequest {
    pub url: String,
    pub token: String,
    pub is_hls: bool,
    pub transcode_session: Option<String>,
    pub reason: String,
}

#[derive(uniffi::Enum)]
pub enum ProgressState {
    Playing,
    Paused,
    Stopped,
}

fn kind_name(kind: MediaKind) -> String {
    match kind {
        MediaKind::Movie => "movie",
        MediaKind::Series => "show",
        MediaKind::Episode => "episode",
        MediaKind::Other => "other",
    }
    .to_owned()
}

fn to_library_item(item: MediaItem) -> LibraryItem {
    let watched = item.extra.view_count.unwrap_or(0) > 0;
    LibraryItem {
        id: item.id,
        kind: kind_name(item.kind),
        title: item.title,
        subtitle: item.subtitle,
        episode_label: item.episode_label,
        year: item.extra.year,
        duration_ms: item.duration_ms,
        resume_ms: item.resume_ms.unwrap_or(0),
        poster: item.poster,
        backdrop: item.extra.art,
        summary: item.summary,
        watched,
    }
}

#[derive(uniffi::Record)]
pub struct HourForecast {
    pub hour_label: String,
    pub temp: f64,
    pub code: u8,
    pub glyph: String,
    pub precip_pct: u8,
}

#[derive(uniffi::Record)]
pub struct DayForecast {
    pub date_iso: String,
    pub high: f64,
    pub low: f64,
    pub code: u8,
    pub glyph: String,
    pub precip_pct: u8,
}

#[derive(uniffi::Record)]
pub struct WeatherInfo {
    pub temperature: f64,
    pub feels_like: Option<f64>,
    pub condition: String,
    pub glyph: String,
    pub high: Option<f64>,
    pub low: Option<f64>,
    pub wind: Option<f64>,
    pub humidity: Option<u8>,
    pub hourly: Vec<HourForecast>,
    pub daily: Vec<DayForecast>,
}

#[derive(uniffi::Record)]
pub struct AlertInfo {
    pub event: String,
    pub headline: String,
    pub severity: String,
    pub description: String,
}

#[derive(uniffi::Record)]
pub struct LeafChargeInfo {
    pub target_pct: u8,
    pub charging: bool,
    pub start_pct: u8,
    pub minutes_left: i64,
    pub stop_at_epoch_secs: i64,
    pub band_label: String,
}

#[derive(uniffi::Record)]
pub struct PlaceInfo {
    pub label: String,
    pub latitude: f64,
    pub longitude: f64,
    pub timezone: String,
}

fn widget_client() -> Result<reqwest::Client, BridgeError> {
    reqwest::Client::builder()
        .connect_timeout(std::time::Duration::from_secs(5))
        .timeout(std::time::Duration::from_secs(15))
        .user_agent("tvdash-android/0.1.0")
        .build()
        .map_err(|_| BridgeError::Unavailable)
}

#[derive(uniffi::Record)]
pub struct ScoreboardGameInfo {
    pub key: String,
    pub league_label: String,
    pub status: String,
    pub status_text: String,
    pub header_text: String,
    pub away_name: String,
    pub away_score: String,
    pub away_leading: bool,
    pub home_name: String,
    pub home_score: String,
    pub home_leading: bool,
    pub venue: String,
    pub broadcasts: String,
    pub group_title: String,
    pub group_is_live: bool,
}

#[uniffi::export]
pub fn fetch_scoreboard_games(
    password: String,
    day_iso: String,
) -> Result<Vec<ScoreboardGameInfo>, BridgeError> {
    if password.trim().is_empty() {
        return Err(BridgeError::Unavailable);
    }
    let cfg = EventsConfig::default();
    let page = runtime()?
        .block_on(fetch_sql_scoreboard(&cfg, &password, &day_iso, "", false))
        .map_err(|_| BridgeError::Unreachable)?;
    let mut out = Vec::new();
    for group in page.groups {
        for g in group.games {
            out.push(ScoreboardGameInfo {
                key: g.key,
                league_label: g.league_label,
                status: g.status,
                status_text: g.status_text,
                header_text: g.header_text,
                away_name: g.away_name,
                away_score: g.away_score,
                away_leading: g.away_leading,
                home_name: g.home_name,
                home_score: g.home_score,
                home_leading: g.home_leading,
                venue: g.venue,
                broadcasts: g.broadcasts,
                group_title: group.title.clone(),
                group_is_live: group.is_live,
            });
        }
    }
    Ok(out)
}

#[uniffi::export]
pub fn geocode_place(query: String) -> Result<Vec<PlaceInfo>, BridgeError> {
    let http = widget_client()?;
    let places = runtime()?
        .block_on(weather::geocode(&http, weather::GEOCODING_BASE, &query))
        .map_err(|_| BridgeError::Unreachable)?;
    Ok(places
        .into_iter()
        .map(|p| PlaceInfo {
            label: p.label,
            latitude: p.latitude,
            longitude: p.longitude,
            timezone: p.timezone,
        })
        .collect())
}

#[uniffi::export]
pub fn fetch_weather(lat: f64, lon: f64, timezone: String) -> Result<WeatherInfo, BridgeError> {
    let http = widget_client()?;
    let w = runtime()?
        .block_on(weather::fetch(&http, weather::DEFAULT_BASE, (lat, lon), Units::Fahrenheit, &timezone))
        .map_err(|_| BridgeError::Unreachable)?;
    Ok(WeatherInfo {
        temperature: w.temperature,
        feels_like: w.feels_like,
        condition: w.condition,
        glyph: weather::weather_glyph(w.code, w.is_day).to_owned(),
        high: w.high,
        low: w.low,
        wind: w.wind,
        humidity: w.humidity,
        hourly: w
            .hourly
            .into_iter()
            .take(24)
            .map(|h| HourForecast {
                hour_label: h.at.format("%-I %p").to_string(),
                temp: h.temp,
                code: h.code,
                glyph: weather::weather_glyph(h.code, h.is_day).to_owned(),
                precip_pct: h.precip_pct.unwrap_or(0),
            })
            .collect(),
        daily: w
            .daily
            .into_iter()
            .take(6)
            .map(|d| DayForecast {
                date_iso: d.date.format("%Y-%m-%d").to_string(),
                high: d.high,
                low: d.low,
                code: d.code,
                glyph: weather::weather_glyph(d.code, true).to_owned(),
                precip_pct: d.precip_pct.unwrap_or(0),
            })
            .collect(),
    })
}

#[uniffi::export]
pub fn fetch_alerts(lat: f64, lon: f64, contact: String) -> Result<Vec<AlertInfo>, BridgeError> {
    let http = widget_client()?;
    let alerts = runtime()?
        .block_on(nws::fetch(&http, nws::DEFAULT_BASE, (lat, lon), &contact))
        .map_err(|_| BridgeError::Unreachable)?;
    Ok(alerts
        .into_iter()
        .map(|a| AlertInfo {
            event: a.event,
            headline: a.headline.unwrap_or_default(),
            severity: a.severity,
            description: a.description.unwrap_or_default(),
        })
        .collect())
}

#[uniffi::export]
pub fn fetch_leaf_charge(base_url: String) -> Result<LeafChargeInfo, BridgeError> {
    let http = widget_client()?;
    let info = runtime()?
        .block_on(my_dashboard::fetch_charge(&http, &base_url))
        .map_err(|_| BridgeError::Unreachable)?;
    if let Some(s) = info.session {
        Ok(LeafChargeInfo {
            target_pct: info.target_pct,
            charging: true,
            start_pct: s.start_pct,
            minutes_left: s.minutes,
            stop_at_epoch_secs: s.stop_at.timestamp(),
            band_label: s.band.label().to_owned(),
        })
    } else {
        Ok(LeafChargeInfo {
            target_pct: info.target_pct,
            charging: false,
            start_pct: 0,
            minutes_left: 0,
            stop_at_epoch_secs: 0,
            band_label: String::new(),
        })
    }
}

#[uniffi::export]
pub fn create_link_code(client_id: String) -> Result<LinkCode, BridgeError> {
    let account = PlexAccount::new(DEFAULT_ACCOUNT_URL, &client_id)?;
    let pin = runtime()?.block_on(account.create_pin())?;
    Ok(LinkCode { id: pin.id, code: pin.code, expires_in_seconds: pin.expires_in.as_secs() })
}

#[uniffi::export]
pub fn check_link_code(client_id: String, id: u64) -> Result<Option<String>, BridgeError> {
    let account = PlexAccount::new(DEFAULT_ACCOUNT_URL, &client_id)?;
    Ok(runtime()?.block_on(account.check_pin(id))?)
}

#[derive(uniffi::Object)]
pub struct PlexSession {
    client: PlexClient,
    name: String,
    token: String,
}

#[uniffi::export]
pub fn connect_plex(client_id: String, account_token: String) -> Result<Arc<PlexSession>, BridgeError> {
    let account = PlexAccount::new(DEFAULT_ACCOUNT_URL, &client_id)?;
    let server = runtime()?.block_on(account.discover_secure(&account_token))?;
    let client = PlexClient::new(&server.url, &server.access_token, &client_id)?;
    Ok(Arc::new(PlexSession { client, name: server.name, token: server.access_token }))
}

#[uniffi::export]
impl PlexSession {
    pub fn server_name(&self) -> String {
        self.name.clone()
    }

    pub fn continue_watching(&self) -> Result<Vec<ContinueItem>, BridgeError> {
        let items = runtime()?.block_on(self.client.continue_watching())?;
        Ok(items
            .into_iter()
            .map(|item| ContinueItem {
                id: item.id,
                kind: kind_name(item.kind),
                title: item.title,
                subtitle: item.subtitle,
                episode_label: item.episode_label,
                duration_ms: item.duration_ms,
                resume_ms: item.resume_ms.unwrap_or(0),
                poster: item.poster,
                backdrop: item.extra.art,
            })
            .collect())
    }

    pub fn recently_added(&self, limit: u32) -> Result<Vec<LibraryItem>, BridgeError> {
        let items = runtime()?.block_on(self.client.recently_added(limit))?;
        Ok(items.into_iter().map(to_library_item).collect())
    }

    /// Counts titles by their own release date, from `since` to `until` (`YYYY-MM-DD`).
    pub fn new_releases(&self, since: String, until: String) -> Result<NewReleases, BridgeError> {
        let releases = runtime()?.block_on(self.client.new_releases(&since, &until))?;
        Ok(NewReleases { count: releases.count, newest: releases.newest.map(to_library_item) })
    }

    pub fn sections(&self) -> Result<Vec<LibrarySection>, BridgeError> {
        let rows = runtime()?.block_on(self.client.sections())?;
        Ok(rows
            .into_iter()
            .filter(|s| s.kind == "movie" || s.kind == "show")
            .map(|s| LibrarySection { key: s.key, title: s.title, kind: s.kind, item_count: s.item_count })
            .collect())
    }

    pub fn random_movies(&self, section_key: String, limit: u32) -> Result<Vec<LibraryItem>, BridgeError> {
        let rows = runtime()?.block_on(self.client.random_movies(&section_key, limit))?;
        Ok(rows.into_iter().map(to_library_item).collect())
    }

    pub fn random_shows(&self, section_key: String, limit: u32) -> Result<Vec<LibraryItem>, BridgeError> {
        let rows = runtime()?.block_on(self.client.unstarted_random_shows(&section_key, limit))?;
        Ok(rows.into_iter().map(to_library_item).collect())
    }

    pub fn letter_counts(&self, section_key: String) -> Result<Vec<LetterCount>, BridgeError> {
        let rows = runtime()?.block_on(self.client.section_letter_counts(&section_key, None))?;
        Ok(rows.into_iter().map(|(letter, count)| LetterCount { letter, count }).collect())
    }

    pub fn browse_letter(&self, section_key: String, letter: String) -> Result<Vec<LibraryItem>, BridgeError> {
        let rows = runtime()?.block_on(self.client.section_letter(&section_key, &letter, LibrarySort::TitleAsc, None))?;
        Ok(rows.into_iter().map(to_library_item).collect())
    }

    pub fn movie_detail(&self, rating_key: String) -> Result<MovieInfo, BridgeError> {
        let d = runtime()?.block_on(self.client.movie_detail(&rating_key))?;
        let mut people: Vec<PersonRecord> = d
            .crew
            .iter()
            .take(1)
            .map(|p| PersonRecord { name: p.name.clone(), role: p.role.clone(), thumb: p.thumb.clone() })
            .collect();
        for p in &d.cast {
            if people.len() >= 16 {
                break;
            }
            if !people.iter().any(|existing| existing.name == p.name) {
                people.push(PersonRecord { name: p.name.clone(), role: p.role.clone(), thumb: p.thumb.clone() });
            }
        }
        Ok(MovieInfo {
            id: d.item.id,
            title: d.item.title,
            summary: d.summary,
            year: d.year,
            content_rating: d.content_rating,
            audience_rating: d.audience_rating,
            genres: d.genres,
            duration_ms: d.duration_ms,
            resume_ms: d.view_offset_ms,
            watched: d.view_count > 0,
            resolution: d.resolution,
            audio: d.audio,
            cast: d.cast.into_iter().map(|p| p.name).take(12).collect(),
            people,
            collections: d.collections,
            poster: d.thumb.or(d.item.poster),
            backdrop: d.art,
        })
    }

    pub fn show_seasons(&self, show_key: String) -> Result<Vec<SeasonRecord>, BridgeError> {
        let rows = runtime()?.block_on(self.client.show_seasons(&show_key))?;
        Ok(rows
            .into_iter()
            .map(|s| SeasonRecord {
                id: s.rating_key,
                index: s.index,
                title: s.title,
                episode_count: s.leaf_count,
                watched_count: s.viewed_leaf_count,
                poster: s.thumb,
                summary: s.summary,
            })
            .collect())
    }

    pub fn season_episodes(&self, season_key: String) -> Result<Vec<EpisodeRecord>, BridgeError> {
        let rows = runtime()?.block_on(self.client.season_episodes(&season_key))?;
        Ok(rows
            .into_iter()
            .map(|e| EpisodeRecord {
                id: e.rating_key,
                index: e.index,
                season_index: e.season_index,
                title: e.title,
                summary: e.summary,
                duration_ms: e.duration_ms,
                resume_ms: e.view_offset_ms.unwrap_or(0),
                watched: e.view_count > 0,
                poster: e.thumb,
            })
            .collect())
    }

    pub fn collections(&self, section_key: String) -> Result<Vec<CollectionRecord>, BridgeError> {
        let rows = runtime()?.block_on(self.client.collections(&section_key))?;
        Ok(rows
            .into_iter()
            .map(|c| CollectionRecord {
                id: c.rating_key,
                title: c.title,
                item_count: c.child_count,
                watched_count: c.watched_count,
                poster: c.thumb,
                summary: c.summary,
                min_year: c.min_year,
                max_year: c.max_year,
            })
            .collect())
    }

    /// Watched titles in one collection. `collections` can't tell, because Plex leaves it out of the list.
    pub fn collection_watched_count(&self, collection_key: String) -> Result<u32, BridgeError> {
        Ok(runtime()?.block_on(self.client.collection_watched_count(&collection_key))?)
    }

    pub fn collection_items(&self, collection_key: String) -> Result<Vec<LibraryItem>, BridgeError> {
        let (rows, _) = runtime()?.block_on(self.client.collection_entries(&collection_key))?;
        Ok(rows.into_iter().map(to_library_item).collect())
    }

    pub fn poster_bytes(&self, path: String, max_height: u32) -> Result<Vec<u8>, BridgeError> {
        Ok(runtime()?.block_on(self.client.fetch_poster_path(&path, max_height))?)
    }

    pub fn backdrop_bytes(&self, path: String, width: u32, height: u32) -> Result<Vec<u8>, BridgeError> {
        Ok(runtime()?.block_on(self.client.fetch_backdrop_path(&path, width, height))?)
    }

    pub fn person_thumb_bytes(&self, thumb: String, size: u32) -> Result<Vec<u8>, BridgeError> {
        Ok(runtime()?.block_on(self.client.fetch_person_thumb(&thumb, size))?)
    }

    pub fn set_watched(&self, rating_key: String, watched: bool) -> Result<(), BridgeError> {
        Ok(runtime()?.block_on(self.client.scrobble(&rating_key, watched))?)
    }

    pub fn open_stream(&self, id: String) -> Result<StreamRequest, BridgeError> {
        let url = runtime()?.block_on(self.client.direct_stream_endpoint(&id))?;
        Ok(StreamRequest {
            url,
            token: self.token.clone(),
            is_hls: false,
            transcode_session: None,
            reason: "direct-play".to_owned(),
        })
    }

    pub fn plan_stream(&self, id: String, capabilities: StreamCapabilities) -> Result<StreamRequest, BridgeError> {
        let caps = StreamRequestCaps {
            video_codecs: capabilities.video_codecs,
            audio_codecs: capabilities.audio_codecs,
            subtitle_codecs: capabilities.subtitle_codecs,
            max_bitrate_kbps: capabilities.max_bitrate_kbps,
            session_id: capabilities.session_id,
            force_transcode: capabilities.force_transcode,
        };
        let plan = runtime()?.block_on(self.client.plan_stream(&id, &caps))?;
        Ok(StreamRequest {
            url: plan.url,
            token: self.token.clone(),
            is_hls: plan.is_hls,
            transcode_session: plan.transcode_session,
            reason: plan.reason,
        })
    }

    pub fn stop_transcode(&self, session_id: String) -> Result<(), BridgeError> {
        Ok(runtime()?.block_on(self.client.stop_transcode(&session_id))?)
    }

    pub fn report_progress(
        &self,
        id: String,
        position_ms: u64,
        duration_ms: Option<u64>,
        state: ProgressState,
    ) -> Result<(), BridgeError> {
        let state = match state {
            ProgressState::Playing => PlayState::Playing,
            ProgressState::Paused => PlayState::Paused,
            ProgressState::Stopped => PlayState::Stopped,
        };
        Ok(runtime()?.block_on(self.client.report_item_progress(&id, position_ms, duration_ms, state))?)
    }
}

#[cfg(target_os = "android")]
mod android {
    use jni::EnvUnowned;
    use jni::errors::ThrowRuntimeExAndDefault;
    use jni::jni_mangle;
    use jni::objects::JObject;

    #[jni_mangle("io.github.wolvie1975.tvdash.TvdashApplication")]
    pub fn init_verifier<'caller>(
        mut env: EnvUnowned<'caller>,
        _instance: JObject<'caller>,
        context: JObject<'caller>,
    ) {
        env.with_env(|env| rustls_platform_verifier::android::init_with_env(env, context))
            .resolve::<ThrowRuntimeExAndDefault>();
    }
}
