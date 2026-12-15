package marinefish.model;

public class Fish {

    private final String id;
    private final String nameCn;
    private final String latin;
    private final String family;
    private final String habitat;
    private final Double maxLengthCm;
    private final String note;
    private final String source;

    public Fish(String id, String nameCn, String latin, String family,
                String habitat, Double maxLengthCm, String note, String source) {
        checkField(id, "id", true);
        checkField(nameCn, "中文名", true);
        checkField(latin, "学名", false);
        checkField(family, "科", false);
        checkField(habitat, "生境", false);
        checkField(note, "笔记", false);
        checkField(source, "来源", false);

        if (maxLengthCm != null && (maxLengthCm < 0 || maxLengthCm > 10000)) {
            throw new IllegalArgumentException("体长必须在 0 到 10000 之间");
        }

        this.id = id;
        this.nameCn = nameCn;
        this.latin = latin == null ? "" : latin;
        this.family = family == null ? "" : family;
        this.habitat = habitat == null ? "" : habitat;
        this.maxLengthCm = maxLengthCm;
        this.note = note == null ? "" : note;
        this.source = source == null ? "" : source;
    }

    private static void checkField(String value, String name, boolean mustHave) {
        if (value == null) {
            if (mustHave) throw new IllegalArgumentException(name + "不能为空");
            return;
        }
        if (mustHave && value.trim().isEmpty()) {
            throw new IllegalArgumentException(name + "不能为空");
        }
        if (value.contains("|") || value.contains("\n") || value.contains("\r")) {
            throw new IllegalArgumentException(name + "不能包含竖线或换行");
        }
    }

    public String getId() { return id; }
    public String getNameCn() { return nameCn; }
    public String getLatin() { return latin; }
    public String getFamily() { return family; }
    public String getHabitat() { return habitat; }
    public Double getMaxLengthCm() { return maxLengthCm; }
    public String getNote() { return note; }
    public String getSource() { return source; }

    public String toColumns() {
        String length = (maxLengthCm == null) ? "" : maxLengthCm.toString();
        return id + "|" + nameCn + "|" + latin + "|" + family + "|"
                + habitat + "|" + length + "|" + note + "|" + source;
    }

    public static Fish fromColumns(String[] fields) {
        if (fields == null || fields.length != 8) {
            throw new IllegalArgumentException("必须正好是 8 列");
        }
        Double length = null;
        if (!fields[5].isEmpty()) {
            try {
                length = Double.parseDouble(fields[5]);
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException("体长不是数字: " + fields[5]);
            }
        }
        return new Fish(fields[0], fields[1], fields[2], fields[3],
                fields[4], length, fields[6], fields[7]);
    }
}