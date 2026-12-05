package mahilo.bootstrap.settings

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path}
import cats.effect.{IO, Ref}
import mahilo.bootstrap.DotEnv

/** Cấu hình của server, ghép từ ba lớp (ưu tiên từ trên xuống):
  *
  *   1. lựa chọn trên trang Settings của giao diện web, lưu ở file `uiFile` (mặc định `.env.local`)
  *   2. biến môi trường thật
  *   3. file `.env` của dự án (cấu hình mặc định)
  *
  * Một biến đã đặt ở lớp 1 thì lớp 1 quyết định, kể cả khi giá trị rỗng: nhờ vậy giao diện
  * web "tắt" được một giá trị có trong `.env`. Muốn quay về `.env` thì xoá ghi đè (`None`).
  */
final class SettingsStore private (
    uiFile: Path,
    environment: Map[String, String],
    dotEnv: Map[String, String],
    overrides: Ref[IO, Map[String, String]]
):

  def file: Path = uiFile

  def resolve(ui: Map[String, String], key: String): ResolvedSetting =
    ui.get(key) match
      case Some(v) => ResolvedSetting(Some(v).filter(_.nonEmpty), SettingSource.Ui)
      case None =>
        environment.get(key).filter(_.nonEmpty).map(v => ResolvedSetting(Some(v), SettingSource.Environment))
          .orElse(dotEnv.get(key).filter(_.nonEmpty).map(v => ResolvedSetting(Some(v), SettingSource.DotEnvFile)))
          .getOrElse(ResolvedSetting(None, SettingSource.Default))

  /** Ảnh chụp cấu hình hiện tại, dạng hàm tra cứu mà `ServerMain` dùng. */
  def snapshot: IO[String => Option[String]] =
    overrides.get.map(ui => key => resolve(ui, key).value)

  def current: IO[Map[String, String]] = overrides.get

  /** Áp dụng thay đổi từ giao diện web rồi ghi xuống file. `None` = bỏ ghi đè, quay về `.env`. */
  def update(changes: Map[String, Option[String]]): IO[Unit] =
    overrides
      .updateAndGet(m => changes.foldLeft(m) { case (acc, (k, v)) => v.fold(acc - k)(acc.updated(k, _)) })
      .flatMap(m => IO.blocking(Files.write(uiFile, SettingsStore.render(m).getBytes(StandardCharsets.UTF_8))).void)

object SettingsStore:

  def load(uiFile: String, dotEnvFile: String, environment: Map[String, String]): IO[SettingsStore] =
    IO.blocking(DotEnv.load(uiFile) -> DotEnv.load(dotEnvFile)).flatMap { (ui, dot) =>
      Ref.of[IO, Map[String, String]](ui).map(SettingsStore(Path.of(uiFile), environment, dot, _))
    }

  /** Ghi theo định dạng `.env`, để mở bằng tay vẫn đọc được. Giá trị luôn đặt trong nháy kép. */
  def render(values: Map[String, String]): String =
    val header = List(
      "# Do trang Settings của giao diện web Mahilo tạo ra. Ghi đè lên .env và biến môi trường.",
      "# Xoá file này để quay về cấu hình mặc định trong .env. KHÔNG commit (có thể chứa API key)."
    )
    // Bỏ nháy kép và ký tự điều khiển: một dấu xuống dòng sẽ thành một biến mới khi đọc lại.
    def clean(v: String) = v.filterNot(c => c == '"' || c.isControl)
    (header ++ values.toList.sortBy(_._1).map((k, v) => s"$k=\"${clean(v)}\"")).mkString("", "\n", "\n")
