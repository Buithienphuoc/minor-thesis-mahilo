package mahilo.bootstrap.devteam

/** Kịch bản cho LLM giả lập: tác giả viết app quản lý sinh viên, ba reviewer tìm lỗi thật
  * qua 3 phiên bản (2 vòng yêu cầu sửa, vòng 3 cả team approve).
  *
  *   v1  bản đầu: SQL injection, top(n) sắp ngược, NaN khi bảng rỗng, rò rỉ Statement, println...
  *       → cả ba REQUEST_CHANGES
  *   v2  sửa gần hết, nhưng delete() bị lỗi mới (`> 1`), validation bằng require(), sort cả bảng trong RAM
  *       → BugReviewer, DesignReviewer REQUEST_CHANGES; SecurityReviewer APPROVE (kèm một góp ý nhỏ)
  *   v3  sửa nốt, thêm test cho delete và cho LIKE  → cả ba APPROVE
  *
  * Code là dữ liệu của kịch bản (một chuỗi), không được biên dịch cùng dự án. Mỗi dòng comment bắt đầu bằng
  * `[L12]` hoặc `[L12-14]` để giao diện web gắn nó vào đúng dòng code của phiên bản được review.
  */
object DevTeamScript:

  val request = "Viết app quản lý sinh viên (thêm, tìm theo tên, xoá, GPA trung bình, top N) bằng Scala + JDBC."

  final val LastVersion = 3

  def code(version: Int): String = versions(math.min(math.max(version, 1), LastVersion) - 1)._1
  def changes(version: Int): String = versions(math.min(math.max(version, 1), LastVersion) - 1)._2

  /** Review của `reviewer` cho phiên bản `version`; sau bản cuối thì mặc định approve. */
  def review(reviewer: String, version: Int): Review =
    reviews.getOrElse((reviewer, version), Review(reviewer, ReviewVerdict.Approve, "LGTM."))

  /** Câu tác giả nhắn cho reviewer khi gửi một phiên bản. */
  def askForReview(version: Int): String =
    if version == 1 then s"Nhờ review StudentApp v1: ${changes(1)} Gọi get_code để xem code nhé."
    else s"Mình đã push v$version. ${changes(version)} Nhờ review lại giúp."

  /** Câu tác giả báo người dùng khi cả team approve. */
  def doneMessage(version: Int): String =
    s"Cả 3 reviewer đã APPROVE StudentRepository v$version sau ${version - 1} vòng sửa. " +
      "Đã sửa: SQL injection, top(n) trả sinh viên điểm thấp nhất, NaN khi bảng rỗng, rò rỉ Statement/ResultSet, " +
      "delete() luôn trả false (lỗi mới ở v2), validation chuyển sang Either, LIKE escape %/_, thêm 6 test. Sẵn sàng merge."

  // ------------------------------------------------------------------ Code

  private val v1 =
    """// ===== StudentApp.scala =====
      |import java.sql.Connection
      |
      |case class Student(id: Int, name: String, email: String, gpa: Double)
      |
      |class StudentApp(conn: Connection):
      |
      |  def add(name: String, email: String, gpa: Double): Unit =
      |    conn.createStatement().executeUpdate(
      |      s"INSERT INTO students(name, email, gpa) VALUES ('$name', '$email', $gpa)")
      |
      |  def search(keyword: String): List[Student] =
      |    val rs = conn.createStatement()
      |      .executeQuery(s"SELECT * FROM students WHERE name LIKE '%$keyword%'")
      |    var out = List[Student]()
      |    while rs.next() do
      |      out = out :+ Student(rs.getInt(1), rs.getString(2), rs.getString(3), rs.getDouble(4))
      |    out
      |
      |  def averageGpa(): Double =
      |    val all = search("")
      |    all.map(_.gpa).sum / all.size
      |
      |  def top(n: Int): List[Student] =
      |    search("").sortBy(_.gpa).take(n)
      |
      |  def delete(id: Int) =
      |    conn.createStatement().executeUpdate("DELETE FROM students WHERE id = " + id)
      |    println("deleted student " + id)
      |""".stripMargin.stripTrailing

  private val v2 =
    """// ===== Student.scala =====
      |final case class Student(id: Int, name: String, email: String, gpa: Double)
      |
      |// ===== StudentRepository.scala =====
      |import java.sql.{Connection, ResultSet}
      |import scala.util.Using
      |
      |final class StudentRepository(conn: Connection):
      |
      |  def add(name: String, email: String, gpa: Double): Unit =
      |    require(gpa >= 0 && gpa <= 4, "gpa phải trong [0, 4]")
      |    require(email.contains("@"), "email không hợp lệ")
      |    Using.resource(conn.prepareStatement("INSERT INTO students(name, email, gpa) VALUES (?, ?, ?)")) { st =>
      |      st.setString(1, name); st.setString(2, email); st.setDouble(3, gpa)
      |      st.executeUpdate()
      |    }
      |
      |  def search(keyword: String): List[Student] =
      |    query("SELECT * FROM students WHERE name LIKE ?", "%" + keyword + "%")
      |
      |  def all(): List[Student] = query("SELECT * FROM students")
      |
      |  def averageGpa(): Option[Double] =
      |    val gpas = all().map(_.gpa)
      |    Option.when(gpas.nonEmpty)(gpas.sum / gpas.size)
      |
      |  def top(n: Int): List[Student] = all().sortBy(-_.gpa).take(n)
      |
      |  def delete(id: Int): Boolean =
      |    Using.resource(conn.prepareStatement("DELETE FROM students WHERE id = ?")) { st =>
      |      st.setInt(1, id)
      |      st.executeUpdate() > 1
      |    }
      |
      |  private def query(sql: String, params: String*): List[Student] =
      |    Using.resource(conn.prepareStatement(sql)) { st =>
      |      params.zipWithIndex.foreach((p, i) => st.setString(i + 1, p))
      |      Using.resource(st.executeQuery()) { rs =>
      |        Iterator.continually(rs).takeWhile(_.next()).map(toStudent).toList
      |      }
      |    }
      |
      |  private def toStudent(rs: ResultSet): Student =
      |    Student(rs.getInt("id"), rs.getString("name"), rs.getString("email"), rs.getDouble("gpa"))
      |
      |// ===== StudentRepositorySpec.scala =====
      |class StudentRepositorySpec extends munit.FunSuite:
      |  test("tên chứa SQL không xoá được bảng") {
      |    repo.add("x'); DROP TABLE students;--", "a@b.c", 3.0)
      |    assertEquals(repo.all().size, 1)
      |  }
      |  test("bảng rỗng thì averageGpa = None") { assertEquals(repo.averageGpa(), None) }
      |  test("top(2) trả 2 sinh viên điểm cao nhất") {
      |    List(2.0, 3.9, 3.1).foreach(g => repo.add(s"s$g", "a@b.c", g))
      |    assertEquals(repo.top(2).map(_.gpa), List(3.9, 3.1))
      |  }
      |""".stripMargin.stripTrailing

  private val v3 =
    """// ===== Student.scala =====
      |final case class Student(id: Int, name: String, email: String, gpa: Double)
      |
      |// ===== StudentRepository.scala =====
      |import java.sql.{Connection, ResultSet, Statement}
      |import scala.util.Using
      |
      |final class StudentRepository(conn: Connection):
      |  import StudentRepository.*
      |
      |  /** Trả lỗi nghiệp vụ bằng Left thay vì ném exception. */
      |  def add(name: String, email: String, gpa: Double): Either[String, Student] =
      |    if name.isBlank then Left("Tên không được để trống")
      |    else if !EmailPattern.matches(email) then Left(s"Email không hợp lệ: $email")
      |    else if gpa < MinGpa || gpa > MaxGpa then Left(s"GPA phải trong [$MinGpa, $MaxGpa]")
      |    else
      |      Using.resource(conn.prepareStatement(
      |          "INSERT INTO students(name, email, gpa) VALUES (?, ?, ?)", Statement.RETURN_GENERATED_KEYS)) { st =>
      |        st.setString(1, name); st.setString(2, email); st.setDouble(3, gpa)
      |        st.executeUpdate()
      |        Using.resource(st.getGeneratedKeys) { keys =>
      |          keys.next()
      |          Right(Student(keys.getInt(1), name, email, gpa))
      |        }
      |      }
      |
      |  def search(keyword: String): List[Student] =
      |    query("SELECT * FROM students WHERE name LIKE ? ESCAPE '\\'", "%" + escapeLike(keyword) + "%")
      |
      |  def all(): List[Student] = query("SELECT * FROM students")
      |
      |  def averageGpa(): Option[Double] =
      |    val gpas = all().map(_.gpa)
      |    Option.when(gpas.nonEmpty)(gpas.sum / gpas.size)
      |
      |  /** Để database sắp xếp và cắt, không kéo cả bảng về RAM. */
      |  def top(n: Int): List[Student] = query("SELECT * FROM students ORDER BY gpa DESC LIMIT ?", n)
      |
      |  /** @return true nếu đã xoá đúng một sinh viên */
      |  def delete(id: Int): Boolean =
      |    Using.resource(conn.prepareStatement("DELETE FROM students WHERE id = ?")) { st =>
      |      st.setInt(1, id)
      |      st.executeUpdate() == 1
      |    }
      |
      |  private def query(sql: String, params: Any*): List[Student] =
      |    Using.resource(conn.prepareStatement(sql)) { st =>
      |      params.zipWithIndex.foreach((p, i) => st.setObject(i + 1, p))
      |      Using.resource(st.executeQuery()) { rs =>
      |        Iterator.continually(rs).takeWhile(_.next()).map(toStudent).toList
      |      }
      |    }
      |
      |  private def toStudent(rs: ResultSet): Student =
      |    Student(rs.getInt("id"), rs.getString("name"), rs.getString("email"), rs.getDouble("gpa"))
      |
      |object StudentRepository:
      |  val MinGpa = 0.0
      |  val MaxGpa = 4.0
      |  private val EmailPattern = "[^@\\s]+@[^@\\s]+\\.[^@\\s]+".r
      |  private def escapeLike(s: String): String =
      |    s.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")
      |
      |// ===== StudentRepositorySpec.scala =====
      |class StudentRepositorySpec extends munit.FunSuite:
      |  test("tên chứa SQL không xoá được bảng") {
      |    repo.add("x'); DROP TABLE students;--", "a@b.co", 3.0)
      |    assertEquals(repo.all().size, 1)
      |  }
      |  test("bảng rỗng thì averageGpa = None") { assertEquals(repo.averageGpa(), None) }
      |  test("top(2) trả 2 sinh viên điểm cao nhất") {
      |    List(2.0, 3.9, 3.1).foreach(g => repo.add(s"s$g", "a@b.co", g))
      |    assertEquals(repo.top(2).map(_.gpa), List(3.9, 3.1))
      |  }
      |  test("GPA ngoài [0, 4] bị từ chối") { assert(repo.add("An", "an@b.co", 4.5).isLeft) }
      |  test("delete trả true khi xoá được, false khi id không tồn tại") {
      |    val id = repo.add("An", "an@b.co", 3.0).toOption.get.id
      |    assert(repo.delete(id)); assert(!repo.delete(id))
      |  }
      |  test("search(\"%\") chỉ khớp tên có ký tự %") {
      |    repo.add("An", "an@b.co", 3.0)
      |    assertEquals(repo.search("%"), Nil)
      |  }
      |""".stripMargin.stripTrailing

  private val versions: Vector[(String, String)] = Vector(
    v1 -> "Bản đầu tiên: thêm, tìm theo tên, xoá, GPA trung bình, top N.",
    v2 -> ("Sửa theo vòng 1: PreparedStatement cho mọi câu SQL, top(n) sắp giảm dần, averageGpa trả Option, " +
      "đóng Statement/ResultSet bằng Using, tách Student/StudentRepository mỗi type một file, đọc cột theo tên, " +
      "bỏ println, thêm validate GPA/email và 3 test."),
    v3 -> ("Sửa theo vòng 2: delete() dùng == 1 (v2 lỡ viết > 1), add() trả Either[String, Student] kèm id, " +
      "top(n) dùng ORDER BY ... LIMIT, hằng MinGpa/MaxGpa, escape % và _ trong LIKE, thêm test cho delete, GPA sai và LIKE.")
  )

  // ------------------------------------------------------------------ Review

  private val Bugs     = DevTeamTemplates.bugs.name.value
  private val Design   = DevTeamTemplates.design.name.value
  private val Security = DevTeamTemplates.security.name.value

  import ReviewVerdict.*

  private val reviews: Map[(String, Int), Review] = Map(
    (Bugs, 1) -> Review(Bugs, RequestChanges,
      """[L25] top(n): sortBy(_.gpa) sắp TĂNG dần nên trả về n sinh viên điểm THẤP nhất. Cần sắp giảm dần.
        |[L22] averageGpa(): bảng rỗng thì 0.0 / 0 = NaN, màn hình sẽ in "NaN". Trả Option[Double].
        |[L13-14] Statement và ResultSet không bao giờ được close (L9, L28 cũng vậy): chạy lâu sẽ cạn cursor/connection.
        |[L27-29] delete(): caller không biết có xoá được gì không; id không tồn tại vẫn in "deleted".""".stripMargin),
    (Design, 1) -> Review(Design, RequestChanges,
      """[L4] Student và StudentApp chung một file: quy ước team là mỗi type một file.
        |[L6] StudentApp vừa truy cập DB vừa in console (L29): đổi thành StudentRepository, bỏ println, tầng trên tự log.
        |[L15-17] `var out` + `:+` là O(n²) và mutable: dùng Iterator rồi toList.
        |[L17] rs.getInt(1)... là chỉ số cột "ma thuật": đọc theo tên cột, gom vào toStudent(rs).
        |[L21] averageGpa/top gọi search("") như một mẹo để lấy tất cả (cả L25): thêm all() cho rõ nghĩa.""".stripMargin),
    (Security, 1) -> Review(Security, RequestChanges,
      """[L8] Không validate input: GPA âm hay 11.0, email rỗng đều vào được DB.
        |[L10] [CRITICAL] SQL injection: tên "x'); DROP TABLE students;--" xoá cả bảng. Bắt buộc dùng PreparedStatement.
        |[L14] [CRITICAL] SQL injection tương tự ở search().
        |Không có test nào. Tối thiểu: test injection, test bảng rỗng, test top(n).""".stripMargin),
    (Bugs, 2) -> Review(Bugs, RequestChanges,
      """Các lỗi vòng 1 đã sửa đúng (top ở L27, NaN ở L25, Using ở L13 và L36). Nhưng có lỗi MỚI:
        |[L32] `executeUpdate() > 1`: xoá đúng 1 dòng thì executeUpdate trả 1, nên delete() LUÔN trả false. Phải là `== 1`.
        |[L46-56] Chưa có test cho delete() nên lỗi này lọt qua. Thêm test xoá id có và id không có.""".stripMargin),
    (Design, 2) -> Review(Design, RequestChanges,
      """Tách file, Iterator, toStudent: tốt. Còn:
        |[L10-12] require(...) ném IllegalArgumentException cho lỗi nghiệp vụ, caller phải try/catch. Trả Either[String, Student] (và trả luôn Student vừa tạo có id).
        |[L11] Số 0 và 4 là magic number: đặt hằng MinGpa/MaxGpa.
        |[L27] top(n) kéo cả bảng về RAM rồi sort: để DB làm bằng ORDER BY gpa DESC LIMIT ?.""".stripMargin),
    (Security, 2) -> Review(Security, Approve,
      """Mọi câu SQL đã tham số hoá (L13, L19, L30), có validate, có test injection (L48). APPROVE.
        |[L19] Góp ý nhỏ, không chặn merge: search("%") đang khớp mọi dòng vì % và _ là ký tự đại diện của LIKE; nên escape.""".stripMargin),
    (Bugs, 3) -> Review(Bugs, Approve,
      """[L43] delete() đã dùng `== 1`.
        |[L76-79] Có test cho cả id có lẫn id không có.
        |[L37] top(n) bằng ORDER BY ... DESC LIMIT, đúng thứ tự. LGTM.""".stripMargin),
    (Design, 3) -> Review(Design, Approve,
      """[L12-15] Validation trả Either, không ném exception.
        |[L57-59] Hằng MinGpa/MaxGpa trong companion object.
        |[L37] DB lo sắp xếp và giới hạn. Mỗi type một file. LGTM.""".stripMargin),
    (Security, 3) -> Review(Security, Approve,
      """[L28] LIKE đã escape % và _, kèm test ở L80-83.
        |[L66-69] Test injection còn nguyên, mọi query vẫn tham số hoá. APPROVE.""".stripMargin)
  )
