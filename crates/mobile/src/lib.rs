//! Android's boundary for Plex. Call synchronous exports from an I/O thread.

use std::sync::{Arc, LazyLock};

use tokio::runtime::{Builder, Runtime};
use tvdash_media::plex::{DEFAULT_ACCOUNT_URL, PlexAccount, PlexClient, StreamRequestCaps};
use tvdash_media::{MediaError, MediaSource, PlayState};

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
    pub title: String,
    pub subtitle: Option<String>,
    pub episode_label: Option<String>,
    pub duration_ms: Option<u64>,
    pub resume_ms: u64,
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
                title: item.title,
                subtitle: item.subtitle,
                episode_label: item.episode_label,
                duration_ms: item.duration_ms,
                resume_ms: item.resume_ms.unwrap_or(0),
            })
            .collect())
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
