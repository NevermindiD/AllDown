import os

from src.utils.files import free_path


def test_free_path_returns_same_when_unused(tmp_path):
    p = str(tmp_path / "a.mp3")
    assert free_path(p) == p


def test_free_path_skips_existing_names(tmp_path):
    (tmp_path / "a.mp3").write_bytes(b"1")
    (tmp_path / "a (1).mp3").write_bytes(b"1")
    assert free_path(str(tmp_path / "a.mp3")) == str(tmp_path / "a (2).mp3")


from src.utils.files import find_existing_media, next_name_suffix


def touch(folder, *names):
    for n in names:
        (folder / n).write_bytes(b"x")


def test_existing_media_is_found_by_id_and_extension(tmp_path):
    touch(tmp_path, "Il mio video è bello [abc123].mp4", "Il mio video è bello [abc123].mp3", "other [zzz].mp4")
    assert find_existing_media(str(tmp_path), "abc123", "mp4").endswith("bello [abc123].mp4")
    assert find_existing_media(str(tmp_path), "abc123", ".MP3").endswith("[abc123].mp3")
    assert find_existing_media(str(tmp_path), "abc123", "webm") is None
    assert find_existing_media(str(tmp_path), "nope", "mp4") is None


def test_temporary_files_never_count_as_existing(tmp_path):
    touch(tmp_path, "T [abc].f137.mp4", "T [abc].mp4.part", "T [abc].mp4.ytdl", "T [abc].f140.m4a")
    assert find_existing_media(str(tmp_path), "abc", "mp4") is None
    assert next_name_suffix(str(tmp_path), "abc") == ""


def test_id_with_regex_characters_is_matched_literally(tmp_path):
    touch(tmp_path, "T [a.b+c].mp4")
    assert find_existing_media(str(tmp_path), "a.b+c", "mp4")
    assert find_existing_media(str(tmp_path), "aXb+c", "mp4") is None


def test_next_suffix_skips_numbers_in_use(tmp_path):
    assert next_name_suffix(str(tmp_path), "id1") == ""
    touch(tmp_path, "T [id1].mp4")
    assert next_name_suffix(str(tmp_path), "id1") == " (1)"
    touch(tmp_path, "T [id1] (1).mp4", "T [id1] (2).mp3")
    assert next_name_suffix(str(tmp_path), "id1") == " (3)"


def test_missing_directory_is_harmless(tmp_path):
    assert find_existing_media(str(tmp_path / "nope"), "id", "mp4") is None
    assert next_name_suffix(str(tmp_path / "nope"), "id") == ""
