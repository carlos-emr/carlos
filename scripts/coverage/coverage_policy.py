# Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later
"""Load a frozen coverage seed plus independently editable source records."""
import hashlib
import json
import math
import os
from pathlib import Path, PurePosixPath
import re
import subprocess
import sys
import tempfile

from changed_line_audit import read_jacoco_lines

_SANITIZED_GIT_ENV_KEYS = (
    'GIT_DIR', 'GIT_WORK_TREE', 'GIT_INDEX_FILE', 'GIT_OBJECT_DIRECTORY',
    'GIT_ALTERNATE_OBJECT_DIRECTORIES', 'GIT_COMMON_DIR', 'GIT_NAMESPACE',
    'GIT_SUPER_PREFIX', 'GIT_PREFIX', 'GIT_CONFIG_PARAMETERS',
    'GIT_CONFIG_COUNT', 'GIT_CONFIG_GLOBAL', 'GIT_CONFIG_SYSTEM',
)


def _clean_git_env():
    env = dict(os.environ)
    for key in _SANITIZED_GIT_ENV_KEYS:
        env.pop(key, None)
    return env


def exclusion_blob(evidence, source):
    """Package annotations have no metrics, but their source bytes are still bound."""
    blob = evidence.get('exclusionSourceBlobs', {}).get(source)
    if blob is None:
        tree = evidence.get('sourceTree', '')
        blob = subprocess.check_output(
            ['git', 'rev-parse', '--verify', tree + ':' + source.removeprefix('src/main/java/')],
            text=True,
            env=_clean_git_env(),
        ).strip()
    if not isinstance(blob, str) or not re.fullmatch(r'[0-9a-f]{40}', blob):
        raise ValueError('Exclusion requires a source blob')
    return blob


def read_json(path):
    def unique(pairs):
        result = {}
        for key, value in pairs:
            if key in result:
                raise ValueError('Duplicate coverage key: ' + key)
            result[key] = value
        return result
    return json.loads(path.read_text(encoding='utf-8'), object_pairs_hook=unique)


def source_path(value):
    if (not isinstance(value, str) or not value.startswith('src/main/java/')
            or PurePosixPath(value).as_posix() != value
            or '..' in PurePosixPath(value).parts or '\\' in value):
        raise ValueError('Coverage records require a canonical Java source path')
    return value


def validate_floor(row):
    for metric in ('lines', 'instructions', 'branches'):
        value = row.get(metric)
        if type(value) not in (int, float) or not math.isfinite(value) or not 0 <= value <= 100:
            raise ValueError('Floors must be finite percentages for all three metrics')
    if 'requiredRefusalLines' in row:
        refusals = row['requiredRefusalLines']
        if not isinstance(refusals, list) or any(type(line) is not int or line < 1 for line in refusals):
            raise ValueError('requiredRefusalLines must be a list of positive integers')


def policy_directory(manifest, value):
    if (not isinstance(value, str) or not value or PurePosixPath(value).is_absolute()
            or '..' in PurePosixPath(value).parts or '\\' in value):
        raise ValueError('Coverage directories must be relative to the manifest')
    directory = manifest.parent / value
    if not directory.resolve().is_relative_to(manifest.parent.resolve()):
        raise ValueError('Coverage directory escapes the manifest directory')
    return directory


def read_snapshot(directory, identity):
    if not isinstance(identity, str) or not re.fullmatch(r'[0-9a-f]{64}', identity):
        raise ValueError('Coverage evidence requires a SHA-256 identity')
    path = directory / (identity + '.json')
    if path.is_symlink() or hashlib.sha256(path.read_bytes()).hexdigest() != identity:
        raise ValueError('Coverage evidence digest mismatch: ' + identity)
    return read_json(path)


def read_evidence(directory, identity, base):
    evidence = read_snapshot(directory, identity)
    if 'originalEvidenceSha256' in evidence:
        binding = evidence
        if (set(binding) != {'schemaVersion', 'originalEvidenceSha256', 'exclusionSourceBlobs'}
                or binding['schemaVersion'] != 1 or not isinstance(binding['exclusionSourceBlobs'], dict)):
            raise ValueError('Invalid exclusion evidence binding')
        evidence = read_snapshot(directory, binding['originalEvidenceSha256'])
        if 'originalEvidenceSha256' in evidence:
            raise ValueError('Exclusion evidence bindings cannot be chained')
        original = evidence.get('exclusionSourceBlobs', {})
        if any(binding['exclusionSourceBlobs'].get(path) != blob for path, blob in original.items()):
            raise ValueError('Exclusion binding cannot replace recorded source blobs')
        evidence = dict(evidence, exclusionSourceBlobs=binding['exclusionSourceBlobs'])
    if evidence.get('schemaVersion') != 1 or evidence.get('base') != base:
        raise ValueError('Coverage evidence uses a different schema or reviewed base')
    if (not isinstance(evidence.get('files'), dict)
            or not (evidence['files'] or evidence.get('exclusions'))):
        raise ValueError('Coverage evidence requires source-bound floors or exclusions')
    return evidence


def load_policy(path):
    """Keep v1 readable for importing existing PRs and standalone historical checks."""
    manifest = read_json(path)
    if manifest.get('schemaVersion') != 2:
        return manifest
    records = policy_directory(path, manifest.get('recordsDirectory'))
    evidence_directory = policy_directory(path, manifest.get('evidenceDirectory'))
    seed_id = manifest.get('seedEvidenceSha256')
    seed = read_evidence(evidence_directory, seed_id, manifest.get('base'))
    cache = {seed_id: seed}
    result = {'schemaVersion': 2, 'base': manifest['base'],
              'files': dict(seed['files']), 'exclusions': dict(seed.get('exclusions', {})),
              'zeroCoverageWaivers': dict(seed.get('zeroCoverageWaivers', {})),
              'sourceEvidence': {}, 'exclusionSourceBlobs': dict(seed.get('exclusionSourceBlobs', {})),
              'waiverEvidence': dict.fromkeys(seed.get('zeroCoverageWaivers', {}), seed_id)}
    if set(result['exclusionSourceBlobs']) != set(result['exclusions']):
        raise ValueError('Seed exclusions require exact source blob bindings')
    result['sourceEvidence'] = dict.fromkeys(set(result['files']) | set(result['exclusions']), seed)
    for record_path in sorted(records.rglob('*.json')):
        if record_path.is_symlink() or not record_path.resolve().is_relative_to(records.resolve()):
            raise ValueError('Coverage record escapes its directory')
        record = read_json(record_path)
        source = source_path(record.get('path'))
        if record_path.relative_to(records).as_posix() != source + '.json':
            raise ValueError('Coverage record filename must match its source path')
        if record.get('schemaVersion') != 1:
            raise ValueError('Unsupported source coverage record schema')
        kind = record.get('kind')
        if kind not in ('floor', 'exclusion', 'remove'):
            raise ValueError('Unknown source coverage record kind')
        for key in ('files', 'exclusions', 'zeroCoverageWaivers', 'sourceEvidence', 'exclusionSourceBlobs', 'waiverEvidence'):
            result[key].pop(source, None)
        if kind == 'remove':
            continue  # A still-changed source fails the checker's missing-floor check.
        identity = record.get('evidenceSha256')
        if identity not in cache:
            cache[identity] = read_evidence(evidence_directory, identity, manifest['base'])
        evidence = cache[identity]
        result['sourceEvidence'][source] = evidence
        if kind == 'exclusion':
            exclusion = record.get('exclusion')
            if exclusion != evidence.get('exclusions', {}).get(source) or not isinstance(exclusion, dict):
                raise ValueError('Exclusion is absent from its coverage evidence')
            blob = record.get('sourceBlob')
            if (not isinstance(blob, str) or not re.fullmatch(r'[0-9a-f]{40}', blob)
                    or blob != evidence.get('exclusionSourceBlobs', {}).get(source)):
                raise ValueError('Exclusion source blob disagrees with immutable evidence')
            result['exclusions'][source] = exclusion
            result['exclusionSourceBlobs'][source] = blob
            continue
        floor = record.get('floor')
        measured = evidence['files'].get(source)
        if (not isinstance(floor, dict) or not isinstance(measured, dict)
                or floor.get('sourceBlob') != measured.get('sourceBlob')):
            raise ValueError('Floor is absent from its source-bound coverage evidence')
        validate_floor(floor)
        validate_floor(measured)
        for metric in ('lines', 'instructions', 'branches'):
            if floor[metric] < measured[metric]:
                raise ValueError('Floor cannot be lower than its measured evidence')
        if not set(measured.get('requiredRefusalLines', [])) <= set(floor.get('requiredRefusalLines', [])):
            raise ValueError('Floor cannot discard measured refusal lines')
        result['files'][source] = floor
        if 'zeroCoverageWaiver' in record:
            waiver = record['zeroCoverageWaiver']
            waiver_id = record.get('waiverEvidenceSha256', identity)
            if waiver_id not in cache:
                cache[waiver_id] = read_evidence(evidence_directory, waiver_id, manifest['base'])
            reviewed = cache[waiver_id]
            if (not isinstance(waiver, dict) or waiver != reviewed.get('zeroCoverageWaivers', {}).get(source)
                    or waiver.get('sourceBlob') != floor.get('sourceBlob')
                    or reviewed['files'].get(source, {}).get('sourceBlob') != floor.get('sourceBlob')):
                raise ValueError('Zero-coverage review is absent from its evidence')
            result['zeroCoverageWaivers'][source] = waiver
            result['waiverEvidence'][source] = waiver_id
    return result


def write_json(path, value):
    path = Path(path)
    if path.is_symlink():
        raise ValueError('Refusing to overwrite symlink coverage file: ' + str(path))
    path.parent.mkdir(parents=True, exist_ok=True)
    payload = json.dumps(value, indent=2) + '\n'
    fd, tmp_name = tempfile.mkstemp(prefix=f'.{path.name}.', suffix='.tmp', dir=str(path.parent))
    try:
        with os.fdopen(fd, 'w', encoding='utf-8') as handle:
            handle.write(payload)
        os.replace(tmp_name, path)
    except Exception:
        try:
            os.unlink(tmp_name)
        except OSError:
            pass
        raise


def archive_evidence(directory, raw):
    identity = hashlib.sha256(raw).hexdigest()
    path = directory / (identity + '.json')
    directory.mkdir(parents=True, exist_ok=True)
    if path.exists():
        if path.is_symlink() or path.read_bytes() != raw:
            raise ValueError('Existing coverage evidence has changed')
    else:
        path.write_bytes(raw)
    return identity


def archive_bound_evidence(directory, raw, bindings):
    """Keep original run bytes; bind legacy exclusions in a small immutable companion."""
    identity = archive_evidence(directory, raw)
    original = json.loads(raw).get('exclusionSourceBlobs', {})
    if bindings == original:
        return identity
    binding = {'schemaVersion': 1, 'originalEvidenceSha256': identity,
               'exclusionSourceBlobs': bindings}
    return archive_evidence(directory, (json.dumps(binding, indent=2) + '\n').encode('utf-8'))


def migrate_policy(path):
    """Preserve the complete legacy document byte for byte; never remeasure it."""
    legacy = read_json(path)
    if legacy.get('schemaVersion') != 1 or not legacy.get('files'):
        raise ValueError('Migration requires a nonempty legacy coverage policy')
    bindings = {source: exclusion_blob(legacy, source) for source in sorted(legacy.get('exclusions', {}))}
    identity = archive_bound_evidence(path.parent / 'evidence', path.read_bytes(), bindings)
    write_json(path, {'schemaVersion': 2, 'base': legacy['base'],
                     'seedEvidenceSha256': identity,
                     'recordsDirectory': 'floors', 'evidenceDirectory': 'evidence'})


def retained_refusals(incoming, source, previous, floor):
    retained = previous.get('requiredRefusalLines', [])
    if retained and previous.get('sourceBlob') != floor.get('sourceBlob'):
        mapping = incoming.get('refusalLineMappings', {}).get(source)
        if not isinstance(mapping, dict) or mapping.get('fromSourceBlob') != previous.get('sourceBlob'):
            raise ValueError('Changed source requires an explicit refusal-line mapping: ' + source)
        lines = mapping.get('lines')
        if (not isinstance(lines, dict) or set(lines) != {str(line) for line in retained}
                or any(type(line) is not int or line < 1 for line in lines.values())
                or not set(lines.values()) <= set(floor.get('requiredRefusalLines', []))):
            raise ValueError('Every previous refusal needs a measured destination line: ' + source)
        retained = list(lines.values())
    return sorted(set(floor.get('requiredRefusalLines', [])) | set(retained))


def _jacoco_metrics_for_source(jacoco_lines, source):
    rows = jacoco_lines.get(source, {})
    exec_lines = len(rows)
    cov_lines = sum(1 for ci, _mi, _cb, _mb in rows.values() if ci > 0)
    cov_inst = sum(ci for ci, _mi, _cb, _mb in rows.values())
    miss_inst = sum(mi for _ci, mi, _cb, _mb in rows.values())
    cov_br = sum(cb for _ci, _mi, cb, _mb in rows.values())
    miss_br = sum(mb for _ci, _mi, _cb, mb in rows.values())

    def pct(cov, miss):
        # Not rounded: check-coverage-floors.py compares the same quotient, and 91.67 is more than 11 of 12.
        return 100.0 * cov / (cov + miss) if (cov + miss) else 100.0

    return {
        'executableLines': exec_lines,
        'lines': pct(cov_lines, exec_lines - cov_lines),
        'instructions': pct(cov_inst, miss_inst),
        'branches': pct(cov_br, miss_br),
    }


def import_sources(path, incoming_path, sources, *, allow_cleanroom_rebaseline=False, jacoco_xml=None,
                   correct_rounded_floors=False):
    """Import only selected paths; retain existing higher floors and refusal checks unless clean-room rebaselining.

    With correct_rounded_floors, a floor that is the two-decimal rounding of the new share gives way to that share.
    """
    manifest = read_json(path)
    if manifest.get('schemaVersion') != 2:
        raise ValueError('Migrate the coverage policy before importing source records')
    active = load_policy(path)
    incoming = read_json(incoming_path)
    if incoming.get('schemaVersion') != 1 or incoming.get('base') != manifest['base']:
        raise ValueError('Incoming evidence uses a different schema or reviewed base')

    jacoco_lines = None
    if jacoco_xml is not None:
        jacoco_path = Path(jacoco_xml)
        report_sha = hashlib.sha256(jacoco_path.read_bytes()).hexdigest()
        if incoming.get('baselineReportSha256') != report_sha:
            raise ValueError('Incoming baselineReportSha256 does not match supplied JaCoCo XML')
        jacoco_lines = read_jacoco_lines(jacoco_path, include_branches=True)

    bindings = dict(incoming.get('exclusionSourceBlobs', {}))
    updates = []
    for source in sorted(set(sources)):
        source_path(source)
        record = {'schemaVersion': 1, 'path': source}
        if source in incoming.get('files', {}):
            floor = dict(incoming['files'][source])
            validate_floor(floor)
            if allow_cleanroom_rebaseline and jacoco_lines is not None:
                measured_j = _jacoco_metrics_for_source(jacoco_lines, source)
                if 'executableLines' in floor and floor['executableLines'] != measured_j['executableLines']:
                    raise ValueError(f'Fabricated executableLines mismatch against JaCoCo XML for {source}')
                for metric in ('lines', 'instructions', 'branches'):
                    if floor[metric] > measured_j[metric] + 0.05:
                        raise ValueError(f'Incoming {metric} floor exceeds JaCoCo measurement for {source}')
            previous = {} if allow_cleanroom_rebaseline else active['files'].get(source, {})
            for metric in ('lines', 'instructions', 'branches'):
                # Floors used to be written rounded to two decimals, so an old one may be above the very share it
                # was measured from. Only a person can say so: 90 may as well be exact, and one gap in thousands of
                # instructions rounds to it. 100 is no rounding: it says that nothing is left out.
                prior = previous.get(metric, 0)
                rounded = prior != 100 and prior > floor[metric] and prior == round(floor[metric], 2)
                if rounded and correct_rounded_floors:
                    continue
                if rounded:
                    print(f'{source}: kept the {metric} floor {prior}, above the measured {floor[metric]}. If the '
                          'code has no new gap, the floor was rounded up: pass --correct-rounded-floors.',
                          file=sys.stderr)
                floor[metric] = max(floor[metric], prior)
            refusals = retained_refusals(incoming, source, previous, floor)
            if refusals:
                floor['requiredRefusalLines'] = refusals
            record.update(kind='floor', floor=floor)
            waiver = incoming.get('zeroCoverageWaivers', {}).get(source)
            if waiver is None and floor['lines'] == 0 and not allow_cleanroom_rebaseline:
                prior_waiver = active['zeroCoverageWaivers'].get(source)
                if isinstance(prior_waiver, dict) and prior_waiver.get('sourceBlob') == floor.get('sourceBlob'):
                    waiver = prior_waiver
                    record['waiverEvidenceSha256'] = active['waiverEvidence'][source]
            if waiver is not None:
                if not isinstance(waiver, dict) or waiver.get('sourceBlob') != floor.get('sourceBlob') or floor['lines'] != 0:
                    raise ValueError('Zero-coverage review must match an active zero-floor source blob')
                record['zeroCoverageWaiver'] = waiver
        elif source in incoming.get('exclusions', {}):
            bindings[source] = exclusion_blob(incoming, source)
            record.update(kind='exclusion', exclusion=incoming['exclusions'][source],
                          sourceBlob=bindings[source])
        else:
            raise ValueError('Selected source needs a measured floor or documented exclusion: ' + source)
        updates.append((source, record))
    if not updates:
        raise ValueError('Select at least one source to import')
    identity = archive_bound_evidence(policy_directory(path, manifest['evidenceDirectory']),
                                      incoming_path.read_bytes(), bindings)
    directory = policy_directory(path, manifest['recordsDirectory'])
    for source, record in updates:
        record['evidenceSha256'] = identity
        write_json(directory / (source + '.json'), record)


def measure_from_jacoco(path, jacoco_xml, sources, lane, *, allow_cleanroom_rebaseline=False, head='HEAD',
                        correct_rounded_floors=False):
    """Measure real JaCoCo coverage directly from XML against clean git HEAD and import selected sources."""
    env = _clean_git_env()
    if subprocess.check_output(['git', 'status', '--porcelain', '--untracked-files=all', '--', 'src/main/java'], env=env):
        raise ValueError('Refusing --measure-jacoco with dirty src/main/java working tree')
    manifest = read_json(path)
    if manifest.get('schemaVersion') != 2:
        raise ValueError('Migrate the coverage policy before measuring source records')
    base = manifest['base']
    jacoco_path = Path(jacoco_xml)
    report_sha = hashlib.sha256(jacoco_path.read_bytes()).hexdigest()
    jacoco_lines = read_jacoco_lines(jacoco_path, include_branches=True)

    head_sha = subprocess.check_output(['git', 'rev-parse', '--verify', head + '^{commit}'], text=True, env=env).strip()
    source_tree = subprocess.check_output(['git', 'rev-parse', '--verify', head + ':src/main/java'], text=True, env=env).strip()
    comparison = subprocess.check_output(
        ['git', 'diff', '--no-ext-diff', '--no-textconv', '--no-renames', '--raw', '-z', '--no-abbrev', base, head, '--', 'src/main/java'],
        env=env,
    )
    files = {}
    for source in sorted(set(sources)):
        source_path(source)
        blob = subprocess.check_output(['git', 'rev-parse', '--verify', f'{head}:{source}'], text=True, env=env).strip()
        metrics = _jacoco_metrics_for_source(jacoco_lines, source)
        metrics['sourceBlob'] = blob
        files[source] = metrics

    evidence = {
        'schemaVersion': 1,
        'base': base,
        'sourceTree': source_tree,
        'comparisonSha256': hashlib.sha256(comparison).hexdigest(),
        'baselineCommit': head_sha,
        'baselineSourceTree': source_tree,
        'baselineReportSha256': report_sha,
        'baselineLane': lane,
        'files': files,
    }
    with tempfile.NamedTemporaryFile(mode='w', suffix='.json', encoding='utf-8', delete=False) as tfh:
        tfh.write(json.dumps(evidence, indent=2) + '\n')
        tmp_path = Path(tfh.name)
    try:
        import_sources(
            path,
            tmp_path,
            list(files),
            allow_cleanroom_rebaseline=allow_cleanroom_rebaseline,
            jacoco_xml=jacoco_path,
            correct_rounded_floors=correct_rounded_floors,
        )
    finally:
        tmp_path.unlink(missing_ok=True)


def remove_sources(path, sources):
    """Write kind='remove' tombstones so deleted seed-covered sources do not fall back to seed floors."""
    manifest = read_json(path)
    if manifest.get('schemaVersion') != 2:
        raise ValueError('Migrate the coverage policy before removing source records')
    selected = sorted(set(sources))
    if not selected:
        raise ValueError('Select at least one source to remove')
    directory = policy_directory(path, manifest['recordsDirectory'])
    for source in selected:
        source_path(source)
    for source in selected:
        write_json(directory / (source + '.json'), {'schemaVersion': 1, 'kind': 'remove', 'path': source})

