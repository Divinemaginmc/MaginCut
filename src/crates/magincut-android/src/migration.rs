// SPDX-License-Identifier: AGPL-3.0-or-later

//! The naming migration for drafts written before the MaginCut rebrand.
//! Only known timeline fields and references to renamed built-in packages
//! change. Filenames, clip titles, and third-party package IDs stay as they were.

use concat_effects::Catalogue;
use serde_json::Value;

const TIMELINE_SUFFIXES: &[&str] = &[
    "AllVideos",
    "Animations",
    "Background",
    "Backgrounds",
    "Beats",
    "Blurred",
    "Body",
    "Captions",
    "Collage",
    "Deflickered",
    "Isolated",
    "Linkage",
    "Quality",
    "Smoothed",
    "Stabilized",
];

fn upgrade_id(value: &mut Value, catalogue: &Catalogue) {
    let Some(old) = value.as_str() else {
        return;
    };
    let Some(name) = old.strip_prefix("capcraft.") else {
        return;
    };
    // A still-installed third-party package wins over a rename.
    if catalogue.get(old).is_some() {
        return;
    }
    let new = format!("magincut.{name}");
    if catalogue
        .get(&new)
        .is_some_and(|package| package.folder.is_none() && package.id() == new.as_str())
    {
        *value = Value::String(new);
    }
}

fn upgrade_clips(value: &mut Value, catalogue: &Catalogue) {
    let Some(clips) = value.as_array_mut() else {
        return;
    };
    for clip in clips {
        for chain in ["videoEffects", "filters"] {
            if let Some(links) = clip.get_mut(chain).and_then(Value::as_array_mut) {
                for link in links {
                    if let Some(id) = link.get_mut("id") {
                        upgrade_id(id, catalogue);
                    }
                }
            }
        }
        if let Some(id) = clip.get_mut("transitionIn").and_then(|link| link.get_mut("id")) {
            upgrade_id(id, catalogue);
        }
    }
}

fn upgrade_timeline(timeline: &mut Value, catalogue: &Catalogue) {
    let Some(fields) = timeline.as_object_mut() else {
        return;
    };
    for suffix in TIMELINE_SUFFIXES {
        if let Some(value) = fields.remove(&format!("capcraft{suffix}")) {
            fields.entry(format!("maginCut{suffix}")).or_insert(value);
        }
    }
    if let Some(clips) = fields.get_mut("clips") {
        upgrade_clips(clips, catalogue);
    }
    // Body effects remember the exact added IDs so they can later remove
    // those links without taking off any of the user's other effects.
    if let Some(notes) = fields.get_mut(crate::body::BODY).and_then(Value::as_object_mut) {
        for note in notes.values_mut() {
            if let Some(ids) = note.get_mut("added").and_then(Value::as_array_mut) {
                for id in ids {
                    upgrade_id(id, catalogue);
                }
            }
        }
    }
}

pub(crate) fn upgrade_document(document: &mut Value) {
    let catalogue = Catalogue::builtin();
    // The flat clip list is also the active-timeline mirror in newer files.
    if let Some(clips) = document.get_mut("clips") {
        upgrade_clips(clips, catalogue);
    }
    if let Some(timelines) = document.get_mut("timelines").and_then(Value::as_array_mut) {
        for timeline in timelines {
            upgrade_timeline(timeline, catalogue);
        }
    }
}

#[cfg(test)]
mod tests {
    use serde_json::json;

    use super::upgrade_document;

    #[test]
    fn a_legacy_draft_keeps_effects_sound_transitions_and_edit_metadata() {
        let mut document = json!({
            "name": "capcraft.fade-white",
            "media": [{"path": "/storage/capcraft.video.mp4"}],
            "clips": [{"videoEffects": [{"id": "capcraft.invert"}]}],
            "timelines": [{
                "capcraftCaptions": ["c2"],
                "capcraftQuality": {"c2": "old"},
                "maginCutQuality": {"c2": "new"},
                "maginCutMarkers": [{"name": "First cut", "atUs": 200_000}],
                "capcraftCustomField": "keep me",
                "capcraftBody": {"c1": {"copy": "c3", "added": ["capcraft.rainbow"]}},
                "clips": [{
                    "name": "capcraft.disco-lights",
                    "videoEffects": [
                        {"id": "capcraft.disco-lights", "enabled": false, "params": {"amount": 21}},
                        {"id": "capcraft.third-party"},
                        {"id": "concat.adjust"}
                    ],
                    "filters": [{"id": "capcraft.tremolo"}],
                    "transitionIn": {"id": "capcraft.fade-white", "duration": 0.4}
                }]
            }, {
                "capcraftLinkage": false
            }]
        });
        upgrade_document(&mut document);
        let timeline = &document["timelines"][0];
        assert!(timeline.get("capcraftCaptions").is_none());
        assert_eq!(timeline["maginCutCaptions"], json!(["c2"]));
        assert_eq!(timeline["maginCutQuality"], json!({"c2": "new"}));
        assert_eq!(timeline["maginCutMarkers"][0]["name"], "First cut");
        assert_eq!(timeline["capcraftCustomField"], "keep me");
        assert_eq!(timeline["maginCutBody"]["c1"]["added"][0], "magincut.rainbow");
        assert_eq!(document["timelines"][1]["maginCutLinkage"], false);
        let clip = &timeline["clips"][0];
        assert_eq!(
            clip["videoEffects"][0],
            json!({"id": "magincut.disco-lights", "enabled": false, "params": {"amount": 21}})
        );
        assert_eq!(clip["videoEffects"][1]["id"], "capcraft.third-party");
        assert_eq!(clip["videoEffects"][2]["id"], "concat.adjust");
        assert_eq!(clip["filters"][0]["id"], "magincut.tremolo");
        assert_eq!(
            clip["transitionIn"],
            json!({"id": "magincut.fade-white", "duration": 0.4})
        );
        assert_eq!(
            document["clips"][0]["videoEffects"][0]["id"],
            "magincut.invert"
        );
        assert_eq!(document["name"], "capcraft.fade-white");
        assert_eq!(document["media"][0]["path"], "/storage/capcraft.video.mp4");
        assert_eq!(clip["name"], "capcraft.disco-lights");
        let migrated = document.clone();
        upgrade_document(&mut document);
        assert_eq!(document, migrated);
    }
}
