package util;

import model.SnackItem;
import repository.SnackRepository;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** UTF-8 CSV persistence for snacks and concessions in CSV fallback mode. */
public class FileSnackRepository implements SnackRepository {
    private static final String HEADER = "snack_id,name,category,price,available";
    private final Path file;

    public FileSnackRepository(Path file) throws IOException {
        this.file = CsvUtil.ensureCsvWithHeader(file, HEADER);
    }

    @Override
    public synchronized List<SnackItem> loadAll() throws IOException {
        List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
        List<SnackItem> snacks = new ArrayList<>();
        for (int i = 1; i < lines.size(); i++) {
            String line = lines.get(i);
            if (line.isBlank()) {
                continue;
            }
            List<String> f;
            try {
                f = CsvUtil.parseLine(line);
            } catch (IllegalArgumentException ex) {
                throw new IOException("Malformed CSV at line " + (i + 1) + ".", ex);
            }
            if (f.size() != 5) {
                throw new IOException("Expected 5 CSV fields at line " + (i + 1) + ".");
            }
            snacks.add(new SnackItem(
                    f.get(0),
                    f.get(1),
                    f.get(2),
                    Double.parseDouble(f.get(3)),
                    Boolean.parseBoolean(f.get(4))
            ));
        }
        return snacks;
    }

    @Override
    public synchronized void save(SnackItem snack) throws IOException {
        List<SnackItem> snacks = loadAll();
        for (SnackItem current : snacks) {
            if (current.getSnackId().equalsIgnoreCase(snack.getSnackId())) {
                throw new IOException("Snack ID already exists: " + snack.getSnackId());
            }
        }
        snacks.add(snack);
        rewriteAll(snacks);
    }

    @Override
    public synchronized boolean update(SnackItem snack) throws IOException {
        List<SnackItem> snacks = loadAll();
        for (int i = 0; i < snacks.size(); i++) {
            if (snacks.get(i).getSnackId().equalsIgnoreCase(snack.getSnackId())) {
                snacks.set(i, snack);
                rewriteAll(snacks);
                return true;
            }
        }
        return false;
    }

    @Override
    public synchronized boolean delete(String snackId) throws IOException {
        List<SnackItem> snacks = loadAll();
        boolean removed = snacks.removeIf(s -> s.getSnackId().equalsIgnoreCase(snackId));
        if (removed) {
            rewriteAll(snacks);
        }
        return removed;
    }

    private void rewriteAll(List<SnackItem> snacks) throws IOException {
        StringBuilder sb = new StringBuilder(HEADER).append(System.lineSeparator());
        for (SnackItem s : snacks) {
            sb.append(CsvUtil.toRow(
                    s.getSnackId(),
                    s.getName(),
                    s.getCategory(),
                    Double.toString(s.getPrice()),
                    Boolean.toString(s.isAvailable())
            )).append(System.lineSeparator());
        }
        CsvUtil.atomicWriteString(file, sb.toString(), "snacks-");
    }
}
