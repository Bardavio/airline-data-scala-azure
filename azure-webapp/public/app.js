//Memoria para saber que datos hay donde guarda resultados(rows) y selected id
//Se aplica el state cada vez que hacen load o pulsamos actualizar
//SelectedID para ver que fila de la tabla aparece resaltada
const state = {
  rows: [],
  selectedId: ""
};

const body = document.getElementById("resultsBody");
const details = document.getElementById("resultDetails");
const totalCount = document.getElementById("totalCount");
const searchInput = document.getElementById("searchInput");
const phaseSelect = document.getElementById("phaseSelect");
const refreshButton = document.getElementById("refreshButton");

function text(value) {
  if (value === undefined || value === null) {
    return "";
  }
  return String(value);
}

//Juntamos todos los datos en un haystack para hacer la búsqueda
//Capaz de comprobar que el resultado coincide con la fase seleccionada y el texto de búsqueda
//Se ejecuta dentro del render cuando escribes en el buscador o eliges fase
function matches(row) {
  const search = searchInput.value.trim().toLowerCase();
  const phase = phaseSelect.value;
  const haystack = [
    row.usuario,
    row.fase,
    row.opciones,
    row.resumen,
    row.resultado
  ].map(text).join(" ").toLowerCase();

  return (!phase || row.fase === phase) && (!search || haystack.includes(search));
}

function phaseExists(phases, phase) {
  return phases.some((item) => item === phase);
}

function updatePhaseOptions(rows) {
  const phases = [];
  rows.forEach((row) => {
    if (row.fase && !phaseExists(phases, row.fase)) {
      phases.push(row.fase);
    }
  });

  const current = phaseSelect.value;
  phaseSelect.innerHTML = '<option value="">Todas</option>';
  phases.sort().forEach((phase) => {
    const option = document.createElement("option");
    option.value = phase;
    option.textContent = phase;
    phaseSelect.appendChild(option);
  });
  phaseSelect.value = phaseExists(phases, current) ? current : "";
}

//Borra la tabla y la vuelve a crear con datos que coincidan con búsquedas
//Coge los resultados del state y aplica los filtros de matches
function render() {
  const visibleRows = state.rows.filter(matches);
  totalCount.textContent = visibleRows.length;
  body.innerHTML = "";

  if (visibleRows.length === 0) {
    const row = document.createElement("tr");
    const cell = document.createElement("td");
    cell.className = "empty";
    cell.colSpan = 6;
    cell.textContent = "Sin resultados.";
    row.appendChild(cell);
    body.appendChild(row);
    return;
  }

  visibleRows.forEach((row) => {
    const tr = document.createElement("tr");
    tr.className = row.id === state.selectedId ? "selected" : "";
    tr.addEventListener("click", () => {
      state.selectedId = row.id;
      details.textContent = row.resultado || row.resumen || "Sin detalle.";
      render();
    });

    [
      row.fecha,
      row.usuario,
      row.fase,
      row.opciones,
      row.resumen,
      row.total
    ].forEach((value) => {
      const td = document.createElement("td");
      td.textContent = text(value);
      tr.appendChild(td);
    });

    body.appendChild(tr);
  });
}

//Pide los resultados a la tabla de azure convirtiendo el json en javascript y lo guarda en rows, actualiza las opciones de fase y renderiza la tabla
//Cuando entramos al navegador web y cuando le damos a actualizar
async function loadResults() {
  refreshButton.disabled = true;
  try {
    const response = await fetch("/api/resultados");
    if (!response.ok) {
      throw new Error("Respuesta no valida");
    }
    state.rows = await response.json();
    updatePhaseOptions(state.rows);
    render();
  } catch (error) {
    body.innerHTML = '<tr><td colspan="6" class="empty">No se pudieron cargar los resultados.</td></tr>';
  } finally {
    refreshButton.disabled = false;
  }
}

searchInput.addEventListener("input", render);
phaseSelect.addEventListener("change", render);
refreshButton.addEventListener("click", loadResults);

loadResults();
